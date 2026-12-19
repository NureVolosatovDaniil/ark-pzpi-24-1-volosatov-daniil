param(
    [Parameter(Mandatory)][string]$Api,
    [Parameter(Mandatory)][switch]$DedicatedTestBackend
)
$ErrorActionPreference = 'Stop'
if (-not $DedicatedTestBackend) {
    throw 'Use a dedicated backend/test database; this script creates synthetic records.'
}
. "$PSScriptRoot\Admin-Session.ps1"
$context = New-AdminSession $Api
try {
    $plans = Invoke-AdminApi $context Get '/subscription-plans?size=100' $null
    $plan = $plans.items | Where-Object name -eq 'Extended' | Select-Object -First 1
    if (-not $plan) {
        $plan = Invoke-AdminApi $context Post '/subscription-plans' @{
            name      = 'Extended'
            zoneLimit = 10
            price     = 0
            features  = @{}
        }
    }
    if ($plan.zoneLimit -lt 1) {
        throw 'The available plan does not permit a demonstration zone.'
    }
    $tag = [Guid]::NewGuid().ToString('N').Substring(0, 12)
    $building = Invoke-AdminApi $context Post '/buildings' @{
        name    = "IoT demo $tag"
        address = 'Synthetic test address'
    }
    # Start yesterday in UTC to avoid a boundary mismatch with the configurable server application timezone.
    $subscription = Invoke-AdminApi $context Post '/building-subscriptions' @{
        buildingId = $building.id
        planId     = $plan.id
        startDate  = [DateTime]::UtcNow.AddDays(-1).ToString('yyyy-MM-dd')
        endDate    = [DateTime]::UtcNow.AddDays(7).ToString('yyyy-MM-dd')
        status     = 'ACTIVE'
    }
    $zone = Invoke-AdminApi $context Post '/zones' @{
        buildingId  = $building.id
        name        = "Sensor demo $tag"
        description = 'Isolated synthetic measurements'
    }
    $device = Invoke-AdminApi $context Post '/devices' @{
        zoneId     = $zone.id
        identifier = "iot-demo-$tag"
    }
    $rule = Invoke-AdminApi $context Post '/detection-rules' @{
        zoneId    = $zone.id
        parameter = 'LEAK_SIGNAL'
        operator  = 'EQ'
        threshold = 1
        enabled   = $true
    }
    $secret = Read-Host 'Enter a disposable device key (32-72 ASCII characters); enter the same key in the client' -AsSecureString
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
    try {
        $key = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
        if ($key -notmatch '^[!-~]{32,72}$') {
            throw 'Key must contain 32-72 printable ASCII characters without spaces.'
        }
        Invoke-AdminApi $context Put "/devices/$($device.id)/credential" @{
            secret = $key
        } | Out-Null
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
        $key = $null
        $secret = $null
    }
    [PSCustomObject]@{
        buildingId = $building.id
        zoneId     = $zone.id
        deviceId   = $device.id
        ruleId     = $rule.id
    }
}
finally {
    Close-AdminSession $context
}
