param([string]$KeyTool='keytool',[ValidatePattern('^[a-zA-Z0-9_-]+$')][string]$Name='server')
$ErrorActionPreference='Stop'
$directory=Join-Path (Split-Path $PSScriptRoot -Parent) 'var/tls'
New-Item -ItemType Directory -Force -Path $directory | Out-Null
$store=Join-Path $directory ($Name+'.p12')
if(Test-Path -LiteralPath $store){throw 'A keystore already exists; refusing to overwrite it.'}
& $KeyTool -genkeypair -alias leaktrack -storetype PKCS12 -keyalg RSA -keysize 3072 -validity 365 -ext 'SAN=dns:localhost,ip:127.0.0.1' -keystore $store -dname 'CN=localhost'
if($LASTEXITCODE -ne 0){throw 'Keystore generation failed.'}
$certificate=Join-Path $directory ($Name+'.cer')
& $KeyTool -exportcert -rfc -alias leaktrack -keystore $store -file $certificate
if($LASTEXITCODE -ne 0){throw 'Public certificate export failed.'}
Write-Output "Keystore: $store"
Write-Output "Public certificate for local trust: $certificate"
Write-Output 'Set SPRING_PROFILES_ACTIVE=tls, LEAKTRACK_TLS_KEY_STORE=file:<absolute path>, and LEAKTRACK_TLS_KEY_STORE_PASSWORD locally; restart the backend.'
