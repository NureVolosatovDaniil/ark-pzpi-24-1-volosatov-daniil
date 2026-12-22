param(
    [ValidateSet('leaktrack_db','leaktrack_lab3_db','leaktrack_lab3_test_db')][string]$Database = 'leaktrack_lab3_db',
    [string]$HostName = 'localhost', [int]$Port = 5432, [string]$Username,
    [string]$PostgresBin = '', [switch]$Create, [switch]$Upgrade, [switch]$Deployment,
    [ValidateSet('disable','prefer','verify-full')][string]$SslMode = 'prefer',
    [string]$SslRootCert = ''
)
if ($Deployment -and ($Create -or $Upgrade)) {
    throw 'Create the deployment database separately; deployment initialization uses the full schema only.'
}
$ErrorActionPreference = 'Stop'
if ($Database -eq 'leaktrack_db' -and -not $Deployment) {
    throw 'The deployment database requires explicit -Deployment confirmation.'
}
if ($Deployment -and ($Database -ne 'leaktrack_db' -or $SslMode -ne 'verify-full' -or -not $SslRootCert)) {
    throw 'Deployment requires leaktrack_db, verify-full and an explicit public CA file.'
}
if ($SslRootCert) { $SslRootCert = (Resolve-Path -LiteralPath $SslRootCert -ErrorAction Stop).Path }
if (-not $Username) { $Username = Read-Host 'PostgreSQL username' }
$credential = New-Object System.Management.Automation.PSCredential($Username, (Read-Host 'PostgreSQL password' -AsSecureString))
$previous = @{}
Get-ChildItem Env: | Where-Object Name -Like 'PG*' | ForEach-Object { $previous[$_.Name] = $_.Value }
try {
    Get-ChildItem Env: | Where-Object Name -Like 'PG*' | ForEach-Object { Remove-Item -LiteralPath ('Env:' + $_.Name) }
    $env:PGPASSWORD = $credential.GetNetworkCredential().Password
    $env:PGSSLMODE = $SslMode
    $env:PGCONNECT_TIMEOUT = '10'
    $env:PGCHANNELBINDING = if ($Deployment) { 'require' } else { 'prefer' }
    if ($SslRootCert) { $env:PGSSLROOTCERT = $SslRootCert }
    $suffix = if ($env:OS -eq 'Windows_NT') { '.exe' } else { '' }
    $psql = if ($PostgresBin) { Join-Path $PostgresBin ('psql' + $suffix) } else { 'psql' }
    if ($Create) {
        $createdb = if ($PostgresBin) { Join-Path $PostgresBin ('createdb' + $suffix) } else { 'createdb' }
        & $createdb -h $HostName -p $Port -U $Username $Database
        if ($LASTEXITCODE -ne 0) { throw 'Database creation failed; initialization was not attempted.' }
    }
    $actual = & $psql -X -A -t -h $HostName -p $Port -U $Username -d $Database -v ON_ERROR_STOP=1 -c 'SELECT current_database();'
    if ($LASTEXITCODE -ne 0 -or ($actual -join '').Trim() -ne $Database) { throw 'Database identity check failed.' }
    $file = if ($Upgrade) { 'upgrade.sql' } else { 'schema.sql' }
    $schema = Join-Path (Split-Path $PSScriptRoot -Parent) ('database/' + $file)
    & $psql -X -h $HostName -p $Port -U $Username -d $Database -v ON_ERROR_STOP=1 -f $schema
    if ($LASTEXITCODE -ne 0) { throw 'Transactional schema initialization failed; do not drop existing objects.' }
} finally {
    Get-ChildItem Env: | Where-Object Name -Like 'PG*' | ForEach-Object { Remove-Item -LiteralPath ('Env:' + $_.Name) }
    foreach ($name in $previous.Keys) { Set-Item -LiteralPath ('Env:' + $name) -Value $previous[$name] }
    Remove-Variable credential,previous -ErrorAction SilentlyContinue
}
