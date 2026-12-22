# Render and Neon deployment

Commands run from the backend directory unless stated otherwise. The deployment branch is `deployment`. No step requires changes in another laboratory directory. This guide describes configuration and procedures; cloud connectivity, image execution and memory capacity must be verified in the target environment.

## Prerequisites

- JDK 21, the committed Maven Wrapper, Docker for local image verification when available.
- PostgreSQL **18** `psql`, `pg_dump`, `pg_restore` on the operator computer; keep their minor releases maintained. Do not use a client older than the server's major version.
- A Neon PostgreSQL 18 database named `leaktrack_db`, direct unpooled endpoint, Frankfurt region, and a setup account authorized to initialize it.
- Render Free Docker Web Service in Frankfurt, with 512 MB RAM.
- A maintained public CA bundle for native PostgreSQL tools. On Windows, supply an actual PEM bundle from a trusted source; the Windows certificate store is not a PEM filename. Do not export private keys. The container uses `/etc/ssl/certs/ca-certificates.crt`.

Keep secrets out of Git, Docker build arguments, screenshots, command history and logs. Render environment values are runtime configuration. Do not copy a configured local environment or packaged JAR into the image.

## Database initialization

The full `database/schema.sql` creates 15 application tables in a transaction. It accepts only the explicitly named deployment/development/test databases, locks initialization and refuses existing public relations, routines or types. It never drops objects. `database/upgrade.sql` is for the older local schema, not a fresh deployment.

First inspect identity and public objects using the setup role:

```sql
SELECT current_database(), current_user, version();
SELECT c.relkind, c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public';
SELECT p.proname FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public';
SELECT t.typname FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname='public';
```

Do not proceed if this is not the intended empty database. Investigate managed/extension objects rather than deleting them. In DBeaver, connect using the setup role with certificate/hostname verification, select `leaktrack_db`, use explicit transaction mode and execute the **entire** schema as a script. Stop on error and roll back; do not continue failed statements. Confirm successful commit and 15 tables.

Alternatively, in a new PowerShell terminal with PostgreSQL 18 tools on PATH:

```powershell
$ErrorActionPreference = 'Stop'
$dbHost = Read-Host 'Direct Neon hostname (not a pooler)'
$setupUser = Read-Host 'Setup role'
$ca = (Resolve-Path -LiteralPath (Read-Host 'Public CA PEM bundle')).Path
.\scripts\Initialize-Database.ps1 -Database leaktrack_db -Deployment -HostName $dbHost -Username $setupUser -SslMode verify-full -SslRootCert $ca
if ($LASTEXITCODE -ne 0) { throw 'Initialization failed; inspect before proceeding.' }
.\scripts\Verify-Database.ps1 -Database leaktrack_db -Deployment -HostName $dbHost -Username $setupUser -SslMode verify-full -SslRootCert $ca
```

The scripts prompt privately for passwords, replace conflicting PG environment settings for their subprocesses and restore the caller's PG environment. They do not create or upgrade the deployment database. Do not rerun initialization on an initialized database.

## Restricted roles

Execute the following manually as the setup/table owner, only on the approved fresh deployment database. Check your Neon account's role-management permissions first. These roles must not already exist. A failed operation requires inspection, not a blanket grant or superuser workaround.

```sql
BEGIN;
CREATE ROLE leaktrack_app LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
CREATE ROLE leaktrack_archive LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
REVOKE TEMPORARY ON DATABASE leaktrack_db FROM PUBLIC;
GRANT CONNECT ON DATABASE leaktrack_db TO leaktrack_app, leaktrack_archive;
GRANT USAGE ON SCHEMA public TO leaktrack_app, leaktrack_archive;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO leaktrack_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO leaktrack_app;
GRANT EXECUTE ON FUNCTION pg_catalog.pg_advisory_xact_lock(bigint) TO leaktrack_app;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO leaktrack_archive;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO leaktrack_archive;
COMMIT;
```

Set role passwords through DBeaver's secure role editor or interactive `psql` commands `\password leaktrack_app` and `\password leaktrack_archive`, never SQL password literals saved in scripts. Verify neither role has membership in privileged roles such as `neon_superuser`. Runtime needs no schema CREATE/ALTER/DROP, database creation or role management. The setup owner retains DDL rights; the archive role has read-only dump privileges. Reapply explicit grants after a future operator-managed schema change; Hibernate never creates objects.

Confirm the runtime role can read/write the required application tables and cannot create schema objects. Run these checks on synthetic data in a separate test environment first. Database-role passwords and the application's Administrator password are different credentials.

## Docker and Render settings

Local image build, when Docker is available:

```powershell
docker build --pull -t leaktrack-backend .
```

The multistage image uses Java 21 JDK/JRE images, Maven Wrapper verification, a non-root runtime user, maintained CA certificates and PGDG PostgreSQL 18 tools. Build context is self-contained and allowlisted by `.dockerignore`. Database credentials are unnecessary for the build.

Create the service in Render only when deployment is authorized:

| Setting | Value |
|---|---|
| Service | Web Service |
| Branch | `deployment` |
| Region | Frankfurt |
| Runtime | Docker |
| Instance | Free, 512 MB |
| Root directory | `Lab3/pzpi-24-1-volosatov-daniil-task3` |
| Dockerfile path | `./Dockerfile`, relative to root directory |
| Docker build context | `.`, relative to root directory |
| Health check path | `/health` |
| Start command override | None; use image entrypoint |

Java runs as PID 1 and receives SIGTERM directly. Spring graceful shutdown is enabled. The server binds to `0.0.0.0` and uses Render's `PORT`; `EXPOSE 8080` is image metadata, not a fixed listener.

### Environment variables

Set secrets only in Render's environment UI. The image defaults to `render`; explicitly retain that profile. Do not activate `tls`.

| Variable | Value / purpose |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `render` |
| `LEAKTRACK_LAB3_DB_URL` | Direct JDBC URL below; no embedded credentials |
| `LEAKTRACK_LAB3_DB_USERNAME` | `leaktrack_app` |
| `LEAKTRACK_LAB3_DB_PASSWORD` | Runtime role secret |
| `PORT` | Supplied by Render, normally 10000; local fallback 8080 |
| `JAVA_TOOL_OPTIONS` | Image default: `-Xms64m -Xmx256m -Xss512k -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/app/tmp` |
| `TMPDIR` | Image default `/app/tmp` |
| `LEAKTRACK_TIME_ZONE` | `UTC`, or explicitly chosen business timezone |
| `LEAKTRACK_VERIFICATION_FRESHNESS` | Default `5m`; positive duration |
| `LEAKTRACK_BOOTSTRAP_ADMIN_ENABLED` | Normally `false`; initial creation only |
| `LEAKTRACK_BOOTSTRAP_ADMIN_EMAIL` | Initial application Administrator email |
| `LEAKTRACK_BOOTSTRAP_ADMIN_PASSWORD` | Initial Administrator secret; remove after bootstrap |
| `LEAKTRACK_BACKUP_ENABLED` | Default `false`; temporary archive API opt-in |
| `LEAKTRACK_BACKUP_DIRECTORY` | Image default `/app/var/backups`; ephemeral |
| `LEAKTRACK_POSTGRES_BIN` | Leave empty to use PATH, or `/usr/lib/postgresql/18/bin` |
| `LEAKTRACK_BACKUP_SSL_ROOT_CERT` | Default `/etc/ssl/certs/ca-certificates.crt`; public CA bundle |
| `LEAKTRACK_ARCHIVE_DB_USERNAME` | `leaktrack_archive`, required if temporary archive creation is enabled |
| `LEAKTRACK_ARCHIVE_DB_PASSWORD` | Separate archive role secret |
| `LEAKTRACK_ARCHIVE_TIMEOUT` | Default `60s`, accepted 1s?10m per subprocess |
| `LEAKTRACK_RECOVERY_ENABLED` | Default `false`; enable only for a controlled isolated restore |
| `LEAKTRACK_RECOVERY_DB_URL` | Same verified JDBC options; database must be `leaktrack_lab3_recovery_db` |
| `LEAKTRACK_RECOVERY_DB_USERNAME` | Role authorized to create objects in the isolated recovery database |
| `LEAKTRACK_RECOVERY_DB_PASSWORD` | Recovery role secret |

JDBC URL (replace the hostname only):

```text
jdbc:postgresql://<direct-neon-host>:5432/leaktrack_db?currentSchema=public&sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory&connectTimeout=10&socketTimeout=30&tcpKeepAlive=true&channelBinding=require
```

The render guard rejects pooler hostnames, foreign database names, duplicate/unapproved options, non-Neon hostnames and weaker transport/authentication settings. Java's default trust store verifies the certificate and `verify-full` verifies the hostname. `channelBinding=require` is supported by the resolved pgJDBC driver and fails rather than falling back when the endpoint does not offer the required binding. Actual Neon negotiation must be verified after authorization; do not remove the setting to hide a failure.

The render profile fixes archive transport to `verify-full` and required channel binding. Local-only `LEAKTRACK_BACKUP_SSL_MODE` and `LEAKTRACK_BACKUP_CHANNEL_BINDING` settings remain available in the base profile; they are not deployment downgrade switches. Similarly, `SERVER_PORT`, `LEAKTRACK_COOKIE_SECURE` and `LEAKTRACK_TLS_*` configure local operation, not the render profile's fixed security policy. Do not put database test flags in the Render environment.

Hikari uses max 3 connections, minimum idle 0, 10s acquisition, 2s validation, 60s idle timeout and 15m lifetime. Tomcat uses max 25 threads and 2 spare threads. These are starting limits, not a measured 512 MB capacity guarantee. Measure total RSS, not heap alone; archive subprocesses consume additional memory.

## HTTPS, sessions and bootstrap

Render terminates public HTTPS; embedded HTTP is intentional. Forwarded headers are ignored (`server.forward-headers-strategy=none`) because no verified proxy sanitization/address contract is assumed. The application does not derive authorization or client identity from those headers. Responses use relative resource locations; external callers should retain the configured public origin.

Secure/HttpOnly/SameSite=Lax session cookies remain enabled. The render-only filter advertises `Strict-Transport-Security: max-age=31536000` for the deployment's HTTPS-only public origin, without interpreting a spoofable forwarded scheme. There is no `includeSubDomains` or preload declaration. Verify Render's HTTP-to-HTTPS behavior and external response headers after deployment. If absolute URL/client-IP reconstruction is later required, establish the proxy trust contract first.

For the first application launch only, set the bootstrap flag, valid email and a private 12?72 character password fitting within 72 UTF-8 bytes. The bootstrap uses a PostgreSQL advisory lock and creates an Administrator only if none exists. It does not reset an existing password. After successful login, set the flag to `false`, remove the bootstrap password (and optionally email) in Render and apply the environment update/redeploy. Do not retain it in an environment group.

From a separate PowerShell terminal:

```powershell
$api = 'https://<service>.onrender.com'
Invoke-RestMethod "$api/health"
curl.exe -sS -D - -o NUL "$api/health"
```

Both commands use GET. HEAD is not the configured public health operation. `NUL` is the Windows discard target; use `/dev/null` on Linux. Session login requires `GET /api/v1/auth/csrf`, cookie retention, CSRF header on POST login, and a fresh CSRF token afterward. `GET /auth/me` is actually `/api/v1/auth/me`; logout is authenticated and CSRF-protected.

`GET /api/v1/administration/tls` inspects embedded-server TLS only. With render, its disabled status does not mean public HTTPS is disabled. Local PKCS12 TLS remains available through the independent `tls` profile.

## Durable operator backups and isolated recovery

Backend-generated archives under `/app/var/backups` are temporary. They may disappear on restart/redeploy. The existing API supports creation/listing/recovery, not downloading or uploading archive files. Durable backups are created on the administrator's computer. Do not add a paid disk or tunnel the entire database/API as a substitute.

In a dedicated Windows PowerShell terminal, outside the repository for archive storage:

```powershell
$ErrorActionPreference = 'Stop'
Get-ChildItem Env: | Where-Object Name -Like 'PG*' | ForEach-Object { Remove-Item -LiteralPath ('Env:' + $_.Name) }
$dbHost = Read-Host 'Direct Neon hostname'
$env:PGSSLMODE = 'verify-full'
$env:PGSSLROOTCERT = (Resolve-Path -LiteralPath (Read-Host 'Public CA PEM bundle')).Path
$env:PGCHANNELBINDING = 'require'
$env:PGCONNECT_TIMEOUT = '10'
$backupRoot = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'LeakTrackBackups'
New-Item -ItemType Directory -Force $backupRoot | Out-Null
$account = [Security.Principal.WindowsIdentity]::GetCurrent().Name
icacls $backupRoot /inheritance:r /grant:r ($account + ':(OI)(CI)F')
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict archive directory permissions.' }
$archive = Join-Path $backupRoot ('leaktrack-' + [DateTime]::UtcNow.ToString('yyyyMMddTHHmmssZ') + '.dump')
pg_dump --version
```

Pause synthetic writers. Before taking the dump, record source manifests in this same terminal:

```powershell
$countSql = psql -X -A -t -h $dbHost -U leaktrack_archive -W -d leaktrack_db -v ON_ERROR_STOP=1 -c "SELECT string_agg(format('SELECT %L AS table_name, count(*)::bigint AS row_count FROM public.%I', tablename, tablename), ' UNION ALL ' ORDER BY tablename) FROM pg_tables WHERE schemaname='public';"
if ($LASTEXITCODE -ne 0) { throw 'Count query generation failed.' }
$countSql = ($countSql -join '') + ' ORDER BY table_name'
$columnSql = "SELECT table_name, column_name, ordinal_position, data_type, udt_name, character_maximum_length, numeric_precision, numeric_scale, is_nullable, column_default FROM information_schema.columns WHERE table_schema='public' ORDER BY table_name, ordinal_position"
$constraintSql = "SELECT conrelid::regclass AS table_name, conname, contype, pg_get_constraintdef(oid) AS definition FROM pg_constraint WHERE connamespace='public'::regnamespace ORDER BY conrelid::regclass::text, conname"
psql -X --csv -h $dbHost -U leaktrack_archive -W -d leaktrack_db -v ON_ERROR_STOP=1 -c $countSql | Set-Content -Encoding UTF8 ($archive + '.counts.csv')
if ($LASTEXITCODE -ne 0) { throw 'Source counts failed.' }
psql -X --csv -h $dbHost -U leaktrack_archive -W -d leaktrack_db -v ON_ERROR_STOP=1 -c $constraintSql | Set-Content -Encoding UTF8 ($archive + '.constraints.csv')
if ($LASTEXITCODE -ne 0) { throw 'Source constraints failed.' }
psql -X --csv -h $dbHost -U leaktrack_archive -W -d leaktrack_db -v ON_ERROR_STOP=1 -c $columnSql | Set-Content -Encoding UTF8 ($archive + '.columns.csv')
if ($LASTEXITCODE -ne 0) { throw 'Source columns failed.' }
```


Take the dump while writers remain paused, then resume normal operation:

```powershell
pg_dump -h $dbHost -p 5432 -U leaktrack_archive -W -d leaktrack_db --format=custom --no-owner --no-acl --file $archive
if ($LASTEXITCODE -ne 0) { throw 'Backup failed; do not use a partial archive.' }
Get-FileHash -LiteralPath $archive -Algorithm SHA256
```

The password prompt is local and not echoed. Use encrypted local storage where available and protect any copied archive; it contains private application data. On Linux use an owner-only directory (`umask 077`) and the equivalent PostgreSQL commands. Never commit archives.

Create a separate empty `leaktrack_lab3_recovery_db` through the Neon console/setup role. Never restore into `leaktrack_db` or the test database. Use a recovery owner with schema-creation rights; restrict recovery database CONNECT to that owner rather than granting the application role access. Retain the verified TLS environment above and use the recovery endpoint's direct hostname if it differs.

```powershell
$recoveryHost = Read-Host 'Direct recovery endpoint hostname'
$recoveryUser = Read-Host 'Isolated recovery owner'
$target = 'leaktrack_lab3_recovery_db'
$identity = psql -X -A -t -h $recoveryHost -U $recoveryUser -W -d $target -v ON_ERROR_STOP=1 -c 'SELECT current_database();'
if ($LASTEXITCODE -ne 0 -or ($identity -join '').Trim() -ne $target) { throw 'Unexpected recovery database.' }
$objects = psql -X -A -t -h $recoveryHost -U $recoveryUser -W -d $target -v ON_ERROR_STOP=1 -c "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname NOT IN ('pg_catalog','information_schema') AND n.nspname NOT LIKE 'pg_toast%';"
if ($LASTEXITCODE -ne 0 -or ($objects -join '').Trim() -ne '0') { throw 'Recovery target is not empty; investigate managed objects without deleting them.' }
$toc = Join-Path $backupRoot 'restore.toc'
$entries = @(pg_restore --list $archive)
if ($LASTEXITCODE -ne 0) { throw 'Invalid archive.' }
$entries = @($entries | Where-Object { $_ -notmatch '^\d+;\s+\d+\s+\d+\s+SCHEMA\s+-\s+public\s+.*$' })
[IO.File]::WriteAllLines($toc, [string[]]$entries, (New-Object Text.UTF8Encoding($false)))
pg_restore -h $recoveryHost -U $recoveryUser -W -d $target --no-owner --no-acl --exit-on-error --single-transaction --use-list $toc $archive
if ($LASTEXITCODE -ne 0) { throw 'Recovery failed; inspect the target before any further action.' }
```

Only the archive's CREATE SCHEMA public entry is omitted, because an empty database already contains that schema. All application tables, constraints and data remain in the restore. Use only a trusted archive: PostgreSQL archives can contain executable SQL. Retain the terminal through manifest comparison, then close it to discard its PG environment settings.

After restoring, in the same terminal with `$recoveryHost`, `$recoveryUser` and `$target` set:

```powershell
psql -X --csv -h $recoveryHost -U $recoveryUser -W -d $target -v ON_ERROR_STOP=1 -c $countSql | Set-Content -Encoding UTF8 ($archive + '.restored-counts.csv')
if ($LASTEXITCODE -ne 0) { throw 'Recovery counts failed.' }
psql -X --csv -h $recoveryHost -U $recoveryUser -W -d $target -v ON_ERROR_STOP=1 -c $constraintSql | Set-Content -Encoding UTF8 ($archive + '.restored-constraints.csv')
if ($LASTEXITCODE -ne 0) { throw 'Recovery constraints failed.' }
psql -X --csv -h $recoveryHost -U $recoveryUser -W -d $target -v ON_ERROR_STOP=1 -c $columnSql | Set-Content -Encoding UTF8 ($archive + '.restored-columns.csv')
if ($LASTEXITCODE -ne 0) { throw 'Recovery columns failed.' }
if (Compare-Object (Get-Content ($archive + '.counts.csv')) (Get-Content ($archive + '.restored-counts.csv'))) { throw 'Record counts differ.' }
if (@(Import-Csv ($archive + '.counts.csv')).Count -ne 15) { throw 'Expected 15 application tables.' }
if (Compare-Object (Get-Content ($archive + '.columns.csv')) (Get-Content ($archive + '.restored-columns.csv'))) { throw 'Column definitions differ.' }
if (Compare-Object (Get-Content ($archive + '.constraints.csv')) (Get-Content ($archive + '.restored-constraints.csv'))) { throw 'Constraints differ.' }
```

Confirm 15 manifest rows and compare column types/nullability/defaults as well as constraints. Do not run writing tests against the deployment database. For a meaningful count comparison, pause synthetic writers during dump/manifest capture; current live counts can differ legitimately from a backup snapshot. Reapply restricted-role grants if testing application access to the restored database. Do not change the running application's target as an automatic restore step.

The backend archive API retains the same isolation and additionally uses private file permissions, explicit CA propagation after filtering inherited PG variables, and a configurable per-process timeout (60s default). Enabling recovery does not permit a production overwrite. The all-non-system-schema emptiness check may reject managed objects; investigate this on the chosen recovery target without weakening it blindly.

## Native IoT integration

The native client already supports public HTTPS and Windows certificate/hostname verification. No gateway, tunnel, firmware change or local backend certificate is needed for a publicly trusted Render certificate. From the existing Lab4 project directory, on a dedicated synthetic demonstration backend:

```powershell
.\scripts\Provision-Demo.ps1 -Api 'https://<service>.onrender.com' -DedicatedTestBackend
.\scripts\Test-Ingestion.ps1 -Api 'https://<service>.onrender.com' -DeviceId '<returned-device-uuid>' -DedicatedTestDevice
.\build\leaktrack-emulator.exe
```

Provisioning creates synthetic records and requires explicit operator authorization. Its rule is only `LEAK_SIGNAL EQ 1`; local humidity/level/flow alarms do not configure server detection. It creates one zone/device; add two more in the same building for the three-device workload. In the interactive emulator:

```text
set api https://<service>.onrender.com
set device <returned-device-uuid>
key
status
network off
network on
```

Enter the disposable device key privately at the `key` prompt. Do not use the rotation utility as a way to provision a known key: it intentionally does not display its generated value. Offline verification must use the same process, since queue/configuration are RAM-only. Confirm accepted counts rise after reconnection and repeated identifiers do not create duplicate database rows. Wokwi is supplementary and requires separate live verification.

## Local and post-deployment verification

Run a fresh isolated build from the backend directory:

```powershell
.\mvnw.cmd clean verify
```

Opt-in database tests must use an initialized **local** `leaktrack_lab3_test_db`, never `leaktrack_db`. Configure these privately in the same terminal:

| Variable | Purpose |
|---|---|
| `LEAKTRACK_LAB3_TEST_DB_URL`, `LEAKTRACK_LAB3_TEST_DB_USERNAME`, `LEAKTRACK_LAB3_TEST_DB_PASSWORD` | Dedicated writing-test datasource |
| `LEAKTRACK_LAB3_JPA_TESTS=true` | JPA tests |
| `LEAKTRACK_LAB3_API_TESTS=true` | API/persistence, initialization rejection and concurrency tests |
| `LEAKTRACK_LAB3_PERFORMANCE_TESTS=true` | Three devices and ten users, server-only timings |
| `LEAKTRACK_LAB3_ARCHIVE_TESTS=true` | Native archive round trip; also configure a separate empty local recovery database through `LEAKTRACK_RECOVERY_DB_*` |
| `LEAKTRACK_LAB3_DB_TESTS=true` | Read-only connectivity tests, separately expecting the local `leaktrack_lab3_db` datasource |

Run `./mvnw.cmd verify` after configuring the applicable flags. Archive tests consume an empty recovery database; recreate it manually before another round trip. Do not combine `render` with local database tests.

For a real memory-limited container test, create a private ignored `.env.render.local` with the render datasource/role values pointing at a separate non-production Neon test project database named `leaktrack_db`. This is a deployment smoke target, **not** an automated writing-test datasource. Never commit the file or place it in the Docker context. `PORT=8080` permits the following host mapping:

```powershell
docker run -d --name leaktrack-check --memory=512m --memory-swap=512m --cpus=1 --env-file .env.render.local -p 127.0.0.1:8080:8080 leaktrack-backend
docker stats --no-stream leaktrack-check
docker inspect --format '{{.State.OOMKilled}} {{.State.ExitCode}}' leaktrack-check
docker stop --time 30 leaktrack-check
```

A stopped healthy container typically has a normal shutdown exit; inspect logs without printing environment secrets. Measure steady state, three devices every five seconds, up to ten users and an archive operation if enabled. Account for child-process memory. Record actual metrics; do not infer them from heap configuration. Remove the check container when finished.

Post-deployment checklist:

- Warm `/health` returns 200 and verifies PostgreSQL; outages return 503 without details.
- External HTTPS is trusted; HTTP redirects to HTTPS; HSTS and Secure/HttpOnly/SameSite cookies are present.
- Forged forwarded headers do not change identity, authentication or resource access.
- Login/session renewal, CSRF rejection, building scope, technician ownership and account deactivation remain enforced.
- New/identical/conflicting readings return 201/200/409; disabled devices and invalid keys are rejected.
- Configured detection aggregates active incidents; failed repair verification preserves attempts; only authorized dispatcher approval closes eligible incidents.
- Expired subscriptions block new zones without preventing existing repairs/history access.
- Test native offline retry without restarting; verify original IDs in PostgreSQL.
- Exercise Neon suspension/reconnection and Render cold start separately from warm throughput.
- Create a durable archive and verify a restore to the isolated recovery target.

## Limits, troubleshooting and rollback

Render Free can sleep after inactivity, restart, and discard writable files. It has no persistent disk or shell access. Neon can suspend compute; connection recovery and a 10s acquisition timeout do not guarantee an individual request succeeds. IoT requests retain retry/idempotency behavior. Continuous five-second IoT traffic and database health polling affect free-tier usage; monitor both providers' limits.

Render HTTP health checks have a five-second deadline. `/health` may exceed it during the configured 10s pool acquisition or database wake-up. The endpoint remains database-backed; no new unconditional liveness endpoint is introduced. Record failures/recovery during a cold-start test before declaring this reliable. Warm 2s/5s application targets do not include infrastructure wake-up latency.

If startup fails, check the exact database name/profile, required URL options, role grants and committed schema first. A channel-binding or certificate failure is not a reason to downgrade security; inspect the endpoint and CA material. Embedded TLS status is distinct from edge HTTPS. A 503 archive response may indicate missing archive credentials/tools, CA trust, permissions or timeout; subprocess stderr is not returned because it can contain sensitive information.

For rollback, select the last known-good image/deployment through Render and retain compatible schema. No automatic migrations run. Do not drop or restore the live database as a rollback shortcut. Test recovery separately and authorize any cutover explicitly. Removing an accidental bootstrap flag/password does not delete the created account.

Subscription-based general data export remains a scope clarification: administrative configuration transfer is preserved and is not newly plan-gated. No consecutive-humidity logic, exactly-two-reading policy, archive transfer endpoints, paid storage or business workflow changes are introduced.
