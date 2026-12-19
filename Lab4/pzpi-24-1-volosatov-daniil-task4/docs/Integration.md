# Backend integration

Follow [build and run](../README.md#build-and-run) first. All PowerShell examples below run from the Lab4 project directory, even when opened in a new terminal. They use Windows PowerShell 5.1-compatible syntax. PostgreSQL CLI tools and JDK `java`/`keytool` must be on PATH.

Use a disposable `leaktrack_lab3_test_db` and synthetic credentials. Source references: [Lab3 schema](../../../Lab3/pzpi-24-1-volosatov-daniil-task3/database/schema.sql), [datasource configuration](../../../Lab3/pzpi-24-1-volosatov-daniil-task3/src/main/resources/application.yml) and [TLS configuration](../../../Lab3/pzpi-24-1-volosatov-daniil-task3/src/main/resources/application-tls.yml).

## 1. Prepare the backend ? terminal A

If the test database already has the approved schema, skip initialization. Otherwise initialize an **empty** database with an authorized PostgreSQL setup account:

```powershell
$dbSetupUser = Read-Host 'PostgreSQL setup username'
createdb -h localhost -p 5432 -U $dbSetupUser -W leaktrack_lab3_test_db
if ($LASTEXITCODE -ne 0) { throw 'Creation failed; do not initialize an existing database blindly.' }
psql -h localhost -p 5432 -U $dbSetupUser -W -d leaktrack_lab3_test_db -v ON_ERROR_STOP=1 -f '../../Lab3/pzpi-24-1-volosatov-daniil-task3/database/schema.sql'
if ($LASTEXITCODE -ne 0) { throw 'Schema initialization failed.' }
```

The schema's initialization guard accepts `leaktrack_lab3_db` and `leaktrack_lab3_test_db`; use only the latter here. Keep Hibernate `ddl-auto=validate`. Configure terminal A:

```powershell
function Read-LocalSecret([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}
$env:SPRING_PROFILES_ACTIVE = 'tls'
$env:LEAKTRACK_LAB3_DB_URL = 'jdbc:postgresql://localhost:5432/leaktrack_lab3_test_db?currentSchema=public&sslmode=disable'
$env:LEAKTRACK_LAB3_DB_USERNAME = Read-Host 'Test database username'
$env:LEAKTRACK_LAB3_DB_PASSWORD = Read-LocalSecret 'Test database password'
$keystorePath = (Resolve-Path -LiteralPath (Read-Host 'Path to existing PKCS12 keystore')).Path
$env:LEAKTRACK_TLS_KEY_STORE = ([Uri]$keystorePath).AbsoluteUri
$env:LEAKTRACK_TLS_KEY_STORE_PASSWORD = Read-LocalSecret 'Keystore password'
$env:LEAKTRACK_TLS_KEY_ALIAS = 'leaktrack'
$env:LEAKTRACK_TLS_PORT = '8443'
$env:LEAKTRACK_BOOTSTRAP_ADMIN_ENABLED = 'false'
```

Use the actual private-key alias if different. The backend receives a `file:` resource URI; keytool below receives the filesystem path. The keystore must already contain a server certificate valid for `localhost` (DNS SAN), its private key and any required chain. PostgreSQL `sslmode=disable` applies to the local database connection, not to API HTTPS.

For **initial Administrator creation only**, set these before launching an empty test backend:

```powershell
$env:LEAKTRACK_BOOTSTRAP_ADMIN_ENABLED = 'true'
$env:LEAKTRACK_BOOTSTRAP_ADMIN_EMAIL = Read-Host 'Initial Administrator email'
$env:LEAKTRACK_BOOTSTRAP_ADMIN_PASSWORD = Read-LocalSecret 'Initial Administrator password'
```

Disable bootstrap for subsequent launches. Environment variables and shell variables belong to this terminal and its child process; independently opened terminals do not inherit them. Credentials are not written to project files.

## 2. Export public certificates, then start ? terminal A

For a **self-signed local demonstration certificate**, export both public formats before starting the blocking server process. Keytool prompts for the keystore password; `-exportcert` does not export the private key.

```powershell
New-Item -ItemType Directory -Force ./var | Out-Null
keytool -exportcert -storetype PKCS12 -rfc -alias $env:LEAKTRACK_TLS_KEY_ALIAS -keystore $keystorePath -file ./var/backend-public.pem
if ($LASTEXITCODE -ne 0) { throw 'PEM export failed.' }
keytool -exportcert -storetype PKCS12 -alias $env:LEAKTRACK_TLS_KEY_ALIAS -keystore $keystorePath -file ./var/backend-public.cer
if ($LASTEXITCODE -ne 0) { throw 'DER export failed.' }
keytool -printcert -file ./var/backend-public.cer
java -jar '../../Lab3/pzpi-24-1-volosatov-daniil-task3/target/leaktrack-0.0.1-SNAPSHOT.jar'
```

Build the backend separately if its JAR is absent. Leave terminal A running. `-rfc` produces PEM for Python's CA-file loader; omitting it produces DER for Windows import. The two exports represent the same public certificate.

If a CA issued the server certificate, exporting the server alias exports the **leaf**, not a CA bundle. Obtain the issuer's public root/intermediate certificates instead: use the appropriate PEM trust bundle for the gateway, import only the verified root into Windows `CurrentUser\Root`, and install intermediates in `CurrentUser\CA` as needed. Do not treat an arbitrary issued leaf as a root.

## 3. Trust and provision ? terminal B

Use the same Windows account as the native client. Check the exported certificate's provenance, fingerprint, validity and SAN. Only for your own verified **self-signed** demonstration certificate:

```powershell
Import-Certificate -FilePath ./var/backend-public.cer -CertStoreLocation Cert:\CurrentUser\Root
Invoke-RestMethod https://localhost:8443/health
$demo = ./scripts/Provision-Demo.ps1 -Api https://localhost:8443 -DedicatedTestBackend
$demo | Format-List
$deviceId = $demo.deviceId
```

Importing trust is an explicit operator OS action. Never disable certificate/hostname verification. No environment from terminal A is needed here; public files are shared through `var/`. `$demo` and `$deviceId` remain in terminal B. Copy only their non-secret UUID values when another terminal needs them.

The provisioning script manages Administrator login/session/CSRF and prompts separately for a disposable 32?72-character ASCII device key. Retain that key securely for the client. It creates a new building, subscription, zone, active device and **one enabled `LEAK_SIGNAL EQ 1` backend rule**; it may reuse an existing Extended plan. Partial failures can leave synthetic records. `-DedicatedTestBackend` is an operator assertion: confirm terminal A's datasource first.

Local client thresholds are independent of backend rules. Raising humidity, level or flow can trigger a local alarm without creating a backend incident under this single-rule setup. Use water contact (`leakSignal=true`) to exercise the provisioned server rule. Additional server rules require separate authorized configuration; the client does not upload its local thresholds.

Water level is **millimetres in Lab4**, including `input level`, `level_scale_mm`, `level_alarm_mm` and serialized `waterLevel`. Lab3 accepts a decimal field without an explicit unit annotation; the SQL column does not encode a unit. The Vision & Scope specifies metric units without selecting a water-level scale. Match backend water-level rule thresholds to the millimetre convention; no automatic conversion is performed.

## 4. Native delivery and offline recovery ? terminal C

Start the [native emulator](../README.md#build-and-run). Configure the device UUID from terminal B, direct origin `https://localhost:8443`, and the same disposable key using the [runtime commands](../README.md#runtime-configuration).

Use native console commands in this order:

```text
input contact 0
input humidity 45
input level 0
input flow 1
wait 6000
status
network off
wait 12000
status
logs
network on
wait 15000
status
input contact 1
wait 6000
```

Expected with a reachable authorized backend: HTTP 201 acknowledgements, then a growing `queue` during disconnection, followed by increasing `accepted` and falling `queue` after reconnection. New sampling continues throughout; in-flight work may finish after `network off`. Retry payloads retain IDs/timestamps. A zero queue is not guaranteed within a fixed wait if the server is slow or failing. Inspect `paused`/HTTP status and correct credentials/configuration before `resume`. Flow averages need roughly five seconds to settle; see [measurement processing](../README.md#measurement-processing).

Do not restart the process during this test: its queue is RAM-only. Native `wait`/`input` commands are not Wokwi Serial commands.

## 5. Wokwi delivery ? terminals D and E

Follow [Wokwi setup](../README.md#esp32-and-wokwi). In terminal D start the [restricted gateway](../README.md#backend-and-https-tunnel), substituting the actual device UUID and trusted PEM file. In terminal E start the tunnel from that same README section. Both commands block their own terminal; neither requires terminal A's secret environment variables. Install cloudflared first if absent (`winget install --id Cloudflare.cloudflared --exact`).

Never point the tunnel at port 8443 directly. Only the cloudflared-to-loopback-gateway hop uses HTTP; device-to-public-origin and gateway-to-backend hops verify TLS. The gateway forwards only the allowlisted ingestion POST, not administrative or authentication routes.

In Wokwi Serial configure `device`, disposable `key` and the tunnel HTTPS **origin without a trailing slash**. Wait for `clock=1`; use circuit controls for measurements. Repeat `network off`, wait at least 12 real seconds, inspect `status`/`logs`, then `network on` and observe recovery. Wait by elapsed simulator time, not the native `wait` command. Firmware public roots must trust the tunnel's chain; custom deployments may require the public PEM update described in [security requirements](../README.md#security-and-limitations).

## 6. Verify persistence ? terminal B

These live checks write new synthetic readings; run only against the dedicated backend/device:

```powershell
./scripts/Test-Ingestion.ps1 -Api https://localhost:8443 -DeviceId $deviceId -DedicatedTestDevice
# Optional tunnel variant; substitute its current origin:
./scripts/Test-Ingestion.ps1 -Api 'https://<temporary-name>.trycloudflare.com' -DeviceId $deviceId -DedicatedTestDevice -Gateway
. ./scripts/Admin-Session.ps1
$admin = New-AdminSession -Api https://localhost:8443
try {
    Invoke-AdminApi $admin Get "/devices/$deviceId/readings?size=20" $null | ConvertTo-Json -Depth 10
    Invoke-AdminApi $admin Get "/incidents?zoneId=$($demo.zoneId)&size=20" $null | ConvertTo-Json -Depth 10
} finally { Close-AdminSession $admin }
```

Expected test statuses: 201 new event, 200 identical retry, 401 wrong key, 409 conflicting payload, 400 invalid humidity, and 201 separate contact event. The tunnel variant also checks rejection of `/api/v1/auth/login` with 404. Device ingestion uses `X-Device-Key` without session/CSRF; administrative credential rotation uses `PUT /api/v1/devices/{id}/credential` with session and CSRF, handled by the scripts.

In a SQL client connected to `leaktrack_lab3_test_db`, replace `<device-uuid>` with terminal B's actual UUID. These queries are read-only:

```sql
SELECT reading_id, event_identifier, measured_at, leak_signal, humidity, water_level, flow_rate
FROM public.sensor_reading
WHERE device_id = '<device-uuid>'::uuid ORDER BY measured_at DESC LIMIT 20;

SELECT event_identifier, count(*) FROM public.sensor_reading
WHERE device_id = '<device-uuid>'::uuid
GROUP BY event_identifier HAVING count(*) > 1;

SELECT i.incident_id, i.incident_status, i.incident_source, e.reading_id, e.detection_reason
FROM public.detection_evidence e
JOIN public.incident i ON i.incident_id = e.incident_id
JOIN public.sensor_reading r ON r.reading_id = e.reading_id
WHERE r.device_id = '<device-uuid>'::uuid ORDER BY r.measured_at;
```

`uq_device_event` should make the duplicate query empty. Confirm incident/evidence creation for the contact event separately: a 201 reading response or local red LED alone does not establish server detection. Record observed responses and SQL results; these are expected live outcomes, not claims that integration has passed. Automated core/gateway fixture tests are described in [tests](../README.md#tests).

## 7. Stop and revoke

Stop the native process/simulation and press Ctrl+C in the tunnel and gateway terminals. In terminal B rotate only the disposable device key:

```powershell
./scripts/Rotate-DeviceKey.ps1 -Api https://localhost:8443 -DeviceId $deviceId
```

The script uses Administrator/session/CSRF and replaces the key with an undisplayed random value. Clear disposable secrets from simulator inputs/clipboard; never commit them. Stop terminal A with Ctrl+C when finished. No deletion of readings or other users' data is required.
