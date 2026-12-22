param(
    [ValidateSet('leaktrack_db','leaktrack_lab3_db','leaktrack_lab3_test_db','leaktrack_lab3_recovery_db')][string]$Database = 'leaktrack_lab3_db',
    [string]$HostName = 'localhost', [int]$Port = 5432, [string]$Username, [string]$PostgresBin = '',
    [switch]$Deployment, [ValidateSet('disable','prefer','verify-full')][string]$SslMode = 'prefer',
    [string]$SslRootCert = ''
)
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
    $query = "SELECT current_database(), current_schema(); SELECT count(*) AS public_tables FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE'; SELECT incident_status, incident_source, count(*) FROM incident GROUP BY incident_status,incident_source ORDER BY incident_status; SELECT count(*) AS evidence_count FROM detection_evidence; SELECT repair_verification_result, count(*) FROM repair_record GROUP BY repair_verification_result;"
    & $psql -X -h $HostName -p $Port -U $Username -d $Database -v ON_ERROR_STOP=1 -c $query
    if ($LASTEXITCODE -ne 0) { throw 'Database verification failed.' }
} finally {
    Get-ChildItem Env: | Where-Object Name -Like 'PG*' | ForEach-Object { Remove-Item -LiteralPath ('Env:' + $_.Name) }
    foreach ($name in $previous.Keys) { Set-Item -LiteralPath ('Env:' + $name) -Value $previous[$name] }
    Remove-Variable credential,previous -ErrorAction SilentlyContinue
}
