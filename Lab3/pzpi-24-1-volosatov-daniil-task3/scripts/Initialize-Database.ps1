param(
    [ValidateSet('leaktrack_lab3_db','leaktrack_lab3_test_db')][string]$Database='leaktrack_lab3_db',
    [string]$HostName='localhost',[int]$Port=5432,[string]$Username,
    [string]$PostgresBin='',[switch]$Create,[switch]$Upgrade
)
$ErrorActionPreference='Stop'
if (-not $Username) { $Username=Read-Host 'PostgreSQL username' }
$secure=Read-Host 'PostgreSQL password' -AsSecureString
$credential=New-Object System.Management.Automation.PSCredential($Username,$secure)
$previous=$env:PGPASSWORD
try {
    $env:PGPASSWORD=$credential.GetNetworkCredential().Password
    $psql=if($PostgresBin){Join-Path $PostgresBin 'psql.exe'}else{'psql'}
    $createdb=if($PostgresBin){Join-Path $PostgresBin 'createdb.exe'}else{'createdb'}
    if($Create) {
        & $createdb -h $HostName -p $Port -U $Username $Database
        if($LASTEXITCODE -ne 0){throw 'Database creation failed; no initialization was attempted.'}
    }
    $file=if($Upgrade){'upgrade.sql'}else{'schema.sql'}
    $schema=Join-Path (Split-Path $PSScriptRoot -Parent) ('database/'+$file)
    & $psql -X -h $HostName -p $Port -U $Username -d $Database -v ON_ERROR_STOP=1 -f $schema
    if($LASTEXITCODE -ne 0){throw 'Schema initialization failed.'}
} finally {
    $env:PGPASSWORD=$previous
    Remove-Variable secure,credential -ErrorAction SilentlyContinue
}
