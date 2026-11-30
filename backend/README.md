# MediChannel Backend

## Local development

The backend uses Java 25 and Spring Boot 4.1.2. Use the repository Maven wrapper (distribution 3.10.0); a separate Maven installation is not required.

The tracked [`backend/.env.example`](./.env.example) is the local launcher's input template. Spring Boot does **not** load `backend/.env` automatically. The tracked [`run-local.ps1`](./run-local.ps1) explicitly loads `backend/.env` and reads the local cryptographic key files from `%LOCALAPPDATA%\MediChannel\dev-secrets\`.

From the repository root, copy the template only if the local file does not exist:

```powershell
Set-Location .\backend
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

Set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` for a disposable database on your own local PostgreSQL 18 instance. PostgreSQL 18 is the documented development baseline because CI uses it; this is not a stated minimum supported version. Before running the launcher, inspect `DB_URL` privately and confirm it targets your local database. If the target is remote, shared, production, or unclear, stop. The launcher does not enforce a local-only target.

Generate or verify the local key files using the [local secrets guide](../docs/local-development-secrets.md). The JWT variable names in the template and launcher differ; the repository does not include an environment-binding test for the two spellings. The launcher and key files are the existing intended path, but successful JWT binding is unverified. If startup reports missing JWT properties, stop and ask the maintainer rather than guessing a variable name. See the [binding trace and caveat](../docs/local-development-secrets.md#jwt-environment-binding-trace-and-unresolved-spelling).

After confirming the database target:

```powershell
.\run-local.ps1 -ValidateOnly
.\run-local.ps1
```

`-ValidateOnly` checks required database variables and basic key formats; it does not connect to the database, verify its target, or check that the RSA keys match. Flyway is enabled at Spring startup and may apply pending migrations to the configured database. Never run local development against production.

The backend listens on port 8080. After starting against your verified local database, health routes are:

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/health
Invoke-RestMethod http://localhost:8080/api/v1/db-health
```

Public registration creates `CUSTOMER` accounts. `DOCTOR` and `MANAGER` accounts require authorized maintainer provisioning. The code has an optional guarded first-ADMIN bootstrap; it is not an ADMIN account-management feature.

## Configuration and security notes

- The backend requires a database URL, username, and password, email encryption/HMAC keys, and an RSA JWT key pair.
- The email-key legacy `MEDICCHANNEL_*` aliases remain supported; use canonical `MEDICHANNEL_*` names for new configuration.
- Keep backend keys and passwords out of frontend files, Git, logs, and support messages.
- A database-password fallback exists in tracked Spring configuration. Its value is intentionally omitted; do not rely on it. Remediation and rotation require a separate approved task.
- Read the [local secrets guide](../docs/local-development-secrets.md) before configuring local keys.

## API and tests

The current implemented backend routes are health/database-health, authentication, and authenticated CRUD demonstration routes under `/api/v1`. Healthcare domain APIs and STOMP message handlers are not implemented.

From `backend/`, run tests/build with:

```powershell
.\mvnw.cmd --version
.\mvnw.cmd clean verify
```

Tests and build commands do not verify a live deployment or implement missing assignment workflows.
