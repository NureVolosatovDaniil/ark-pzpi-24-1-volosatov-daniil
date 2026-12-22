
param([string]$BaseUrl='http://localhost:8080',[switch]$Backup,[switch]$Recover)
$ErrorActionPreference='Stop'
$origin = [Uri]$BaseUrl
if (-not $origin.IsAbsoluteUri -or $origin.UserInfo -or $origin.Query -or $origin.Fragment -or
        ($origin.Scheme -ne 'https' -and -not ($origin.Scheme -eq 'http' -and $origin.IsLoopback))) {
    throw 'Use an HTTPS origin; HTTP is permitted only for local loopback demonstrations.'
}
function Send-Request {
    param([string]$Method,[string]$Path,$Actor,$Body=$null,[int]$Expected=200,$DeviceKey=$null)
    $headers=@{}
    if($Actor){$headers=$Actor.Headers}
    if($DeviceKey){$headers=@{'X-Device-Key'=$DeviceKey}}
    $parameters=@{Uri=($BaseUrl+$Path);Method=$Method;Headers=$headers;UseBasicParsing=$true}
    if($Actor){$parameters.WebSession=$Actor.Web}
    if($null -ne $Body){$parameters.ContentType='application/json; charset=utf-8';$parameters.Body=[Text.Encoding]::UTF8.GetBytes(($Body|ConvertTo-Json -Depth 20 -Compress))}
    try {$response=Invoke-WebRequest @parameters}
    catch {
        if($_.Exception.Response -and [int]$_.Exception.Response.StatusCode -eq $Expected){Write-Output "Expected HTTP $Expected for $Method $Path" | Out-Host;return $null}
        throw
    }
    if([int]$response.StatusCode -ne $Expected){throw "Unexpected HTTP status for $Method $Path"}
    Write-Output "HTTP $Expected $Method $Path" | Out-Host
    if($response.Content){return ($response.Content|ConvertFrom-Json)}
}
function Connect-Account {
    param([string]$Email,[string]$Password)
    $web=New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $csrf=Invoke-RestMethod -Uri "$BaseUrl/api/v1/auth/csrf" -WebSession $web
    $headers=@{};$headers[$csrf.headerName]=$csrf.token
    $actor=@{Web=$web;Headers=$headers}
    $null=Send-Request POST '/api/v1/auth/login' $actor @{email=$Email;password=$Password}
    $csrf=Invoke-RestMethod -Uri "$BaseUrl/api/v1/auth/csrf" -WebSession $web
    $actor.Headers=@{};$actor.Headers[$csrf.headerName]=$csrf.token
    return $actor
}
function Add-Account {
    param([string]$Role)
    $email=('demo-'+[guid]::NewGuid().ToString('N')+'@example.invalid')
    $password=([guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N'))
    $created=Send-Request POST '/api/v1/users' $admin @{fullName="Synthetic $Role";email=$email;password=$password;role=$Role} 201
    $null=Send-Request PUT "/api/v1/users/$($created.id)/building-access/$($building.id)" $admin $null 204
    return @{Id=$created.id;Actor=(Connect-Account $email $password)}
}
function Submit-Reading {
    param($Device,[bool]$Leak,[string]$Event=[guid]::NewGuid().ToString(),[int]$Expected=201)
    $body=@{eventIdentifier=$Event;measuredAt=[DateTimeOffset]::UtcNow.AddSeconds(-5).ToString('o');leakSignal=$Leak;humidity=40;waterLevel=0;flowRate=0}
    $null=Send-Request POST "/api/v1/iot/devices/$($Device.Id)/readings" $null $body $Expected $Device.Key
    return $body
}
$null=Send-Request GET '/health' $null
$credential=Get-Credential -Message 'Existing LeakTrack Administrator'
try {$admin=Connect-Account $credential.UserName ($credential.GetNetworkCredential().Password)}finally{Remove-Variable credential -ErrorAction SilentlyContinue}
$me=Send-Request GET '/api/v1/auth/me' $admin
if($me.role -ne 'ADMINISTRATOR'){throw 'An Administrator account is required.'}
$building=Send-Request POST '/api/v1/buildings' $admin @{name='Synthetic monitoring building';address='10 Demonstration Street'} 201
$plans=Send-Request GET '/api/v1/subscription-plans?size=100' $admin
$plan=$plans.items|Where-Object {$_.name -eq 'Extended'}|Select-Object -First 1
if(-not $plan){$plan=Send-Request POST '/api/v1/subscription-plans' $admin @{name='Extended';zoneLimit=3;price=0;features=@{responseTimeSummaries=$true}} 201}
$today=[DateTime]::UtcNow.ToString('yyyy-MM-dd')
$null=Send-Request POST '/api/v1/building-subscriptions' $admin @{buildingId=$building.id;planId=$plan.id;startDate=$today;endDate=[DateTime]::UtcNow.AddDays(30).ToString('yyyy-MM-dd');status='ACTIVE'} 201
$devices=@();$zones=@()
for($index=1;$index -le 3;$index++) {
    $zone=Send-Request POST '/api/v1/zones' $admin @{buildingId=$building.id;name="Synthetic zone $index"} 201
    $zones+=,$zone
    $device=Send-Request POST '/api/v1/devices' $admin @{zoneId=$zone.id;identifier=('demo-'+[guid]::NewGuid().ToString('N'))} 201
    $key=([guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N'))
    $null=Send-Request PUT "/api/v1/devices/$($device.id)/credential" $admin @{secret=$key} 204
    $null=Send-Request POST '/api/v1/detection-rules' $admin @{zoneId=$zone.id;parameter='LEAK_SIGNAL';operator='EQ';threshold=1;enabled=$true} 201
    $devices+=,@{Id=$device.id;Key=$key}
    $null=Submit-Reading $devices[-1] $false
}
$dispatcher=Add-Account 'DISPATCHER';$technician=Add-Account 'TECHNICIAN';$resident=Add-Account 'RESIDENT'
$event=Submit-Reading $devices[0] $true
$null=Send-Request POST "/api/v1/iot/devices/$($devices[0].Id)/readings" $null $event 200 $devices[0].Key
$event.leakSignal=$false
$null=Send-Request POST "/api/v1/iot/devices/$($devices[0].Id)/readings" $null $event 409 $devices[0].Key
$incidents=Send-Request GET "/api/v1/incidents?zoneId=$($zones[0].id)" $dispatcher.Actor
if($incidents.totalElements -ne 1){throw 'Expected exactly one detected incident.'}
$incident=$incidents.items[0]
$report=Send-Request POST '/api/v1/resident-reports' $resident.Actor @{zoneId=$zones[0].id;description='Synthetic suspected leak'} 201
$null=Send-Request POST "/api/v1/resident-reports/$($report.id)/review" $dispatcher.Actor @{incidentId=$incident.id}
$null=Send-Request POST "/api/v1/incidents/$($incident.id)/confirmation" $dispatcher.Actor
$work=Send-Request POST '/api/v1/work-orders' $dispatcher.Actor @{incidentId=$incident.id;technicianId=$technician.Id} 201
$null=Send-Request PATCH "/api/v1/work-orders/$($work.id)/status" $technician.Actor @{status='IN_PROGRESS'}
$repair=Send-Request POST '/api/v1/repair-records' $technician.Actor @{workOrderId=$work.id;description='Synthetic first repair'} 201
$null=Send-Request POST "/api/v1/repair-records/$($repair.id)/verification" $dispatcher.Actor @{approved=$false}
$repair=Send-Request POST '/api/v1/repair-records' $technician.Actor @{workOrderId=$work.id;description='Synthetic second repair'} 201
$null=Send-Request POST "/api/v1/repair-records/$($repair.id)/verification" $dispatcher.Actor @{approved=$true} 409

Start-Sleep -Seconds 10

$null=Submit-Reading $devices[0] $false
$null=Send-Request POST "/api/v1/repair-records/$($repair.id)/verification" $dispatcher.Actor @{approved=$true}
$closed=Send-Request GET "/api/v1/incidents/$($incident.id)" $dispatcher.Actor
if($closed.status -ne 'CLOSED'){throw 'Expected verified closure.'}
$null=Send-Request GET "/api/v1/incidents/$($incident.id)/status-history" $dispatcher.Actor
$null=Send-Request GET "/api/v1/incidents/$($incident.id)/detection-evidence" $dispatcher.Actor
$summary=Send-Request GET "/api/v1/buildings/$($building.id)/incident-summary" $dispatcher.Actor
$summary|ConvertTo-Json -Depth 10|Out-Host
$manual=Send-Request POST '/api/v1/incidents' $dispatcher.Actor @{zoneId=$zones[1].id} 201
$null=Send-Request POST "/api/v1/incidents/$($manual.id)/rejection" $dispatcher.Actor @{reason='Synthetic inspection found no leak'}
$configuration=Send-Request GET "/api/v1/administration/buildings/$($building.id)/configuration" $admin
$configuration.name='Synthetic imported configuration'
$null=Send-Request POST '/api/v1/administration/configuration-import' $admin $configuration
$null=Send-Request PUT "/api/v1/devices/$($devices[0].Id)" $admin @{status='INACTIVE'}
$null=Submit-Reading $devices[0] $true ([guid]::NewGuid().ToString()) 401
$null=Send-Request PUT "/api/v1/devices/$($devices[0].Id)" $admin @{status='ACTIVE'}
$null=Send-Request POST '/api/v1/buildings' $technician.Actor @{name='Forbidden';address='Synthetic'} 403
$null=Send-Request DELETE "/api/v1/users/$($resident.Id)/building-access/$($building.id)" $admin $null 204
$null=Send-Request GET "/api/v1/zones/$($zones[0].id)" $resident.Actor $null 404
$null=Send-Request GET '/api/v1/administration/tls' $admin
if($Backup){
    $archive=Send-Request POST '/api/v1/administration/backups' $admin $null 201
    $archive|ConvertTo-Json|Out-Host
    if($Recover){$null=Send-Request POST "/api/v1/administration/backups/$($archive.id)/recovery" $admin $null 204}
}
Write-Output "Demonstration complete. Building ID: $($building.id). Synthetic records were retained."
