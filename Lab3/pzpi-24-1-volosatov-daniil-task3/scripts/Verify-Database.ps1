param([ValidateSet('leaktrack_lab3_db','leaktrack_lab3_test_db','leaktrack_lab3_recovery_db')][string]$Database='leaktrack_lab3_db',
    [string]$HostName='localhost',[int]$Port=5432,[string]$Username,[string]$PostgresBin='')
$ErrorActionPreference='Stop'
if(-not $Username){$Username=Read-Host 'PostgreSQL username'}
$credential=New-Object System.Management.Automation.PSCredential($Username,(Read-Host 'PostgreSQL password' -AsSecureString))
$previous=$env:PGPASSWORD
try {
    $env:PGPASSWORD=$credential.GetNetworkCredential().Password
    $psql=if($PostgresBin){Join-Path $PostgresBin 'psql.exe'}else{'psql'}
    $query="SELECT current_database(), current_schema(); SELECT count(*) AS public_tables FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE'; SELECT incident_status, incident_source, count(*) FROM incident GROUP BY incident_status,incident_source ORDER BY incident_status; SELECT count(*) AS evidence_count FROM detection_evidence; SELECT repair_verification_result, count(*) FROM repair_record GROUP BY repair_verification_result;"
    & $psql -X -h $HostName -p $Port -U $Username -d $Database -v ON_ERROR_STOP=1 -c $query
    if($LASTEXITCODE -ne 0){throw 'Database verification failed.'}
} finally {$env:PGPASSWORD=$previous;Remove-Variable credential -ErrorAction SilentlyContinue}
