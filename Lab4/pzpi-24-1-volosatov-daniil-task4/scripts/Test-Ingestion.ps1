param(
    [Parameter(Mandatory)][string]$Api,
    [Parameter(Mandatory)][Guid]$DeviceId,
    [Parameter(Mandatory)][switch]$DedicatedTestDevice,
    [switch]$Gateway
)
$ErrorActionPreference = 'Stop'
if (-not $DedicatedTestDevice) {
    throw 'Use a disposable device on a dedicated backend/test database.'
}
if ($Api -notmatch '^https://[^/]+$') {
    throw 'An HTTPS origin is required.'
}
$secret = Read-Host 'Disposable device key' -AsSecureString
$pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
$key = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
function Assert-Post {
    param([string]$Body, [string]$Credential, [int]$Expected, [string]$Path)
    $headers = @{
        'X-Device-Key' = $Credential
    }
    try {
        $requestParameters = @{
            Uri = $Api + $Path
            UseBasicParsing = $true
            Method = 'Post'
            Headers = $headers
            ContentType = 'application/json'
            Body = [Text.Encoding]::UTF8.GetBytes($Body)
            MaximumRedirection = 0
        }
        $response = Invoke-WebRequest @requestParameters
        $actual = [int]$response.StatusCode
    }
    catch {
        if ($_.Exception.Response) {
            $actual = [int]$_.Exception.Response.StatusCode
        }
        else {
            throw 'Transport/TLS failure. Certificate verification must remain enabled.'
        }
    }
    if ($actual -ne $Expected) {
        throw "Expected HTTP $Expected; received $actual."
    }
    Write-Host "PASS HTTP $actual"
}
try {
    $route = "/api/v1/iot/devices/$DeviceId/readings"
    $event = 'powershell:' + [Guid]::NewGuid().ToString('N')
    $payload = @{
        eventIdentifier = $event
        measuredAt      = [DateTime]::UtcNow.AddSeconds(-2).ToString('yyyy-MM-ddTHH:mm:ss.fffZ')
        leakSignal      = $false
        humidity        = 45
        waterLevel      = 0
        flowRate        = 0
    } | ConvertTo-Json -Compress
    Assert-Post $payload $key 201 $route
    Assert-Post $payload $key 200 $route
    $wrongKey = if ($key[0] -eq 'x') {
        'y' + $key.Substring(1)
    }
    else {
        'x' + $key.Substring(1)
    }
    Assert-Post $payload $wrongKey 401 $route
    $conflict = $payload.Replace('"humidity":45', '"humidity":46')
    Assert-Post $conflict $key 409 $route
    $invalid = $payload.Replace('"humidity":45', '"humidity":101')
    Assert-Post $invalid $key 400 $route
    # Separate event, same isolated test device: configured LEAK_SIGNAL=1 rule should create one active incident.
    $alarm = @{
        eventIdentifier = ('powershell:' + [Guid]::NewGuid().ToString('N'))
        measuredAt      = [DateTime]::UtcNow.AddSeconds(-2).ToString('yyyy-MM-ddTHH:mm:ss.fffZ')
        leakSignal      = $true
        humidity        = 45
        waterLevel      = 0
        flowRate        = 0
    } | ConvertTo-Json -Compress
    Assert-Post $alarm $key 201 $route
    if ($Gateway) {
        Assert-Post '{}' $key 404 '/api/v1/auth/login'
    }
    Write-Host 'Verify sensor readings, incident and evidence through the authenticated administration API or read-only SQL (README).'
}
finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
    $key = $null
    $secret = $null
}
