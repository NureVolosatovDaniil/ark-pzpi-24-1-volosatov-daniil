param([Parameter(Mandatory)][string]$Api, [Parameter(Mandatory)][Guid]$DeviceId)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\Admin-Session.ps1"
$context = New-AdminSession $Api
try {
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $bytes = New-Object byte[] 40
    $random.GetBytes($bytes)
    $key = [Convert]::ToBase64String($bytes)
    Invoke-AdminApi $context Put "/devices/$DeviceId/credential" @{
        secret = $key
    } | Out-Null
    Write-Host 'Device key rotated; previous key is invalid. The new random key has not been displayed or saved.'
}
finally {
    if ($random) {
        $random.Dispose()
    }
    $key = $null
    Close-AdminSession $context
}
