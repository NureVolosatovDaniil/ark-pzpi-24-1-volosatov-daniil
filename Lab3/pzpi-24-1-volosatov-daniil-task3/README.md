# LeakTrack backend

Java 21 / Spring Boot 4.1.2 backend for building monitoring, incident handling and repair coordination. Spring MVC controllers delegate to transactional services and PostgreSQL repositories. User sessions use CSRF protection; IoT devices authenticate separately with hashed credentials.

## Requirements and local execution

Install JDK 21 and PostgreSQL. Run commands from this directory. Configure `LEAKTRACK_LAB3_DB_USERNAME` and `LEAKTRACK_LAB3_DB_PASSWORD` privately in the current terminal. Local defaults target `leaktrack_lab3_db` on localhost:5432; initialize an empty database from `database/schema.sql` using `scripts/Initialize-Database.ps1`. Existing databases are never dropped or updated automatically.

```powershell
.\mvnw.cmd spring-boot:run
Invoke-RestMethod http://localhost:8080/health
```

On Linux, use `sh ./mvnw`. The `tls` profile supports local PKCS12 configuration through `scripts/Configure-Tls.ps1`. Do not combine it with `render`. Hibernate validates the schema; SQL auto-initialization is disabled.

## API and units

- Health: `GET /health` checks PostgreSQL and returns 200/503.
- Sessions: `GET /api/v1/auth/csrf`, `POST /api/v1/auth/login`, `GET /api/v1/auth/me`, `POST /api/v1/auth/logout`. Retain cookies and refresh CSRF after login; unsafe session requests require the returned CSRF header.
- Device ingestion: `POST /api/v1/iot/devices/{id}/readings`, authenticated by `X-Device-Key`. The JSON fields are `eventIdentifier`, `measuredAt`, `leakSignal`, `humidity`, `waterLevel`, `flowRate`. New/identical events return 201/200; conflicting replay returns 409.
- Humidity is percent; water level is millimetres; flow is litres per minute. Timestamps are UTC instants (ISO 8601, normally `Z`). These declarations do not change numerical values or payloads.

Local IoT alarms and backend detection rules are independent. Enabled matching server rules flag a reading; there is no consecutive-humidity requirement. Dispatcher-approved closure uses the existing fresh-normal-reading check and does not require exactly two readings. Failed verification preserves previous repair attempts.

## Verification

```powershell
.\mvnw.cmd clean verify
```

Ordinary execution runs isolated tests and skips opt-in database suites. Writing integration tests require `leaktrack_lab3_test_db`, the approved schema and separate test credentials. Never use `leaktrack_db` for automated writing tests. See [deployment and verification](docs/Deployment.md) for all environment flags and operator commands.

## Deployment

[Render and Neon deployment guide](docs/Deployment.md) covers Docker, restricted roles, verified TLS, bootstrap, backup/recovery, native IoT integration and rollback. Docker builds this directory independently from source. Render storage is ephemeral; durable archives belong on the administrator's computer. Deployment and database initialization require an operator action; running Maven does neither.
