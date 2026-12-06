# MediChannel Team Onboarding and Collaboration Guide

**Last verified against source:** 30 November 2026
**Scope:** Windows PowerShell onboarding for local development. This guide separates verified behavior from assignment targets.

This guide documents verified source behavior. It does not claim that placeholder pages, database tables, or declared dependencies are complete assignment features.

## 1. Team and requirements context

MediChannel is a university project targeting a healthcare appointment and channelling system, built with:

- Next.js, React, and TypeScript frontend
- Spring Boot, Java, REST, and a declared WebSocket dependency backend
- PostgreSQL with Flyway migrations
- Git and GitHub Actions

The selected assignment authority is [the populated Markdown specification](./assignment/assignment-specification.md). Deployment details are intentionally outside local onboarding; see the [deployment overview](./deployment-overview.md). The selected Section 15 target conflicts with DEP-002 and the original DOCX, and the existing CI/CD/AWS configuration is protected.

The canonical authenticated roles are `CUSTOMER`, `DOCTOR`, `MANAGER`, and `ADMIN`; public Guest is unauthenticated. Frontend route names currently use patient/staff labels for CUSTOMER/MANAGER and must not be silently renamed.

## 2. Prerequisites and version checks

Required tools:

- Git
- JDK 25 (project and CI version)
- Node.js 24 (CI version) and its bundled npm
- PostgreSQL 18 as the documented development baseline because CI uses it; this is **not** a stated minimum supported version

Visual Studio Code is optional. Git and PostgreSQL installer/client minimum versions are not pinned by the repository. Maven is provided by the wrapper; its configured distribution is 3.10.0.

Official download starting points:

- [Git for Windows](https://git-scm.com/download/win)
- [Eclipse Temurin JDK 25](https://adoptium.net/temurin/releases/?version=25) (or another approved JDK 25 distribution)
- [Node.js downloads](https://nodejs.org/en/download) (select Node.js 24)
- [PostgreSQL for Windows](https://www.postgresql.org/download/windows/) (install PostgreSQL 18)
- [Visual Studio Code](https://code.visualstudio.com/download) (optional)

Check installed tools in PowerShell:

```powershell
git --version
java -version
node --version
npm --version
psql --version
code --version # Optional: only if VS Code is installed and on PATH
```

`psql --version` reports the client version, not necessarily the server version. Only after you have confirmed a connection is to your own local development database, query `SHOW server_version;` in that local PostgreSQL session. Do not connect to a remote or production database to perform onboarding checks.

### Clone the current development branch

```powershell
git clone --branch dev https://github.com/darshaanuradha/medichannel.git MediChannel
Set-Location .\MediChannel
git status --short --branch
git pull --ff-only origin dev
```

`dev` is the documented development branch. GitHub Actions currently triggers on `develop` and `main`; this mismatch requires maintainer review. Do not change CI/CD or create a substitute integration branch.

Create a feature branch from the agreed integration branch:

```powershell
git switch -c feature/short-name
```

Keep application changes, documentation, tests, and migration changes in separate focused pull requests whenever possible.

## 3. Repository map

```text
frontend/                 Next.js application
frontend/app/             App Router layouts and route groups
frontend/components/      Shared UI components
frontend/lib/             API, authentication, and server-BFF helpers
frontend/tests/           Vitest unit and mocked route tests
backend/                  Spring Boot application and Maven wrapper
backend/src/main/java/    Controllers, services, repositories, entities, DTOs
backend/src/test/java/    Backend focused tests
backend/src/main/resources/db/migration/  Flyway V1-V5
database/schema.sql       Standalone domain schema snapshot
docs/assignment/          Assignment authority and original assignment files
docs/engineering/         Architecture, state, debt, roadmap, progress, decisions
docs/local-development-secrets.md  Local environment and key-generation guide
docs/deployment-overview.md        Protected deployment context, separate from local setup
.github/workflows/ci.yml  Protected CI/CD workflow
```

## 4. Frontend setup

From the repository root, copy the frontend template only if a local file does not already exist. Do not overwrite or share an existing `.env.local`.

```powershell
Set-Location .\frontend
if (-not (Test-Path .env.local)) { Copy-Item .env.example .env.local }
npm ci
npm run dev
```

Next.js loads environment files from the frontend project directory. The local template supplies `MEDICHANNEL_BACKEND_URL`, `MEDICHANNEL_DEMO_HTTP=false`, and `AUTH_COOKIE_SECURE=false`. `MEDICHANNEL_PUBLIC_ORIGIN` is not required for ordinary local HTTP development. Never put backend secrets or JWT keys in frontend configuration or `NEXT_PUBLIC_*`.

The development server defaults to port 3000. Existing authentication and CRUD route handlers use the server-side BFF. Healthcare pages remain partial/placeholders; a successful frontend build does not prove complete role workflows.

Frontend checks:

```powershell
npm test
npx tsc --noEmit
npm run lint
npm run build
```

`npm test` runs 68 currently recorded Vitest cases across 3 files in the focused mocked suite. These tests do not prove browser flows or a live backend.

Frontend behavior verified in source:

- Public and authentication route groups are under `frontend/app/(public)` and `frontend/app/(auth)`.
- Patient, doctor, staff, and admin route groups map to their role layouts.
- Login, registration, logout, current-user, CSRF, and CRUD requests use Next.js Node.js route handlers.
- The server-side BFF forwards authenticated requests to Spring Boot and stores the JWT in an HTTP-only cookie.
- Several patient, doctor, staff, and admin healthcare pages remain placeholders or static dashboards.
- The CRUD page is a demonstration, not a MediChannel assignment workflow.

## 5. PostgreSQL and backend setup

Create a PostgreSQL 18 instance and disposable database owned by you. The repository does not provision or reset a database. Only run a database creation command while connected to your own local PostgreSQL server; never use production or a shared database:

```sql
CREATE DATABASE medichannel_dev;
```

The datasource uses `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. Before running the backend launcher, inspect `DB_URL` privately and confirm it targets your own loopback PostgreSQL instance and the intended local database. If the target is remote, shared, production, or unclear, stop. Do not paste the connection string into chat, tickets, or logs.

From the repository root:

```powershell
Set-Location .\backend
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

Set the local database values in `backend/.env` without sharing them. Generate the required local key files using [Local development secrets](./local-development-secrets.md). The launcher reads `backend/.env` itself; Spring Boot does not load it automatically.

**Important:** verify the database target before either launcher command. `-ValidateOnly` checks required values and basic key formats but does not check the database target, connect to PostgreSQL, or verify that the RSA keys match. Once the target is confirmed to be local and disposable:

```powershell
.\run-local.ps1 -ValidateOnly
.\run-local.ps1
```

Flyway is enabled at Spring startup and may apply pending migrations to the configured database. The local launcher has no production-database guard. Never run local development against production.

Spring Boot is configured for Java 25 and Spring Boot 4.1.2. The Maven wrapper distribution is 3.10.0:

```powershell
.\mvnw.cmd --version
.\mvnw.cmd clean verify
```

The backend listens on port 8080 and exposes the current health routes:

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/health
Invoke-RestMethod http://localhost:8080/api/v1/db-health
```

Run these health checks only after starting against the verified local database. No command in this guide connects to a production database.

### JWT key environment-name uncertainty

`JwtProperties` binds `medichannel.security.jwt` properties for `privateKeyPem` and `publicKeyPem`; `JwtService` parses PKCS#8 private and X.509 public PEM. The launcher sets `MEDICHANNEL_SECURITY_JWT_PRIVATEKEYPEM` and `MEDICHANNEL_SECURITY_JWT_PUBLICKEYPEM` from local key files. The template and backend README show underscore-separated `...PRIVATE_KEY_PEM`/`...PUBLIC_KEY_PEM`. No test in the repository verifies those environment names through Spring Boot binding, so do not assume they are interchangeable. The launcher is the existing intended path, but its JWT binding is not verified; if it reports missing JWT properties, stop and ask the maintainer rather than guessing another spelling. See the [secrets guide](./local-development-secrets.md).

Backend source areas:

- `controller`: health, CRUD, and authentication boundaries
- `service`: authentication, encryption, JWT, revocation, and user creation
- `repository`: CRUD, user, and revoked-token persistence
- `entity`: CRUD, user, and revoked-token JPA mappings
- `dto`: request/response contracts
- `security`: JWT filter and authentication details
- `config`: CORS, security, password, JWT, and HMAC configuration

The implemented source API base is `/api/v1`:

| Method | Route | Current status |
|---|---|---|
| GET | `/api/v1/health` | Public health check |
| GET | `/api/v1/db-health` | Public database health check |
| POST | `/api/v1/auth/login` | Implemented |
| POST | `/api/v1/auth/register` | Public CUSTOMER registration |
| GET | `/api/v1/auth/me` | Authenticated canonical roles |
| POST | `/api/v1/auth/logout` | Authenticated revocation |
| CRUD | `/api/v1/crud-tests` | Authenticated demonstration |

Do not add or call invented MediChannel healthcare endpoints before contracts are approved and recorded.

## 6. Accounts and login

Public registration creates a `CUSTOMER`. Use a fictional local account and synthetic data. `DOCTOR` and `MANAGER` accounts require authorized maintainer provisioning. The code includes a guarded first-ADMIN bootstrap via optional backend environment settings; it is not an ADMIN account-management feature. Do not attempt to provision other roles through undocumented APIs.

Open the frontend at `http://localhost:3000`. Use `/register` to create a fictional CUSTOMER account and `/login` to sign in. DOCTOR and MANAGER accounts require authorized maintainer provisioning. Do not assume dashboard placeholders represent live or complete assignment workflows.

## 7. Database and migration behavior

The application uses Hibernate `ddl-auto=validate` and Flyway at `classpath:db/migration`, with migrations `V1`–`V7` in the repository. The local launcher can run pending migrations when Spring starts. This guide does not instruct developers to run migrations against existing/shared/production databases.

### Flyway Migration & CI Merge Safeguards (Preventing Merge-to-Main CI Failures)

1. **Pin `.target(...)` in stage-specific Flyway migration tests:**
   When a test verifies an intermediate migration step (for example, `StaffActivationPostgresMigrationTest.flywayBackfillsLegacyRowsBeforeApplyingV6` migrating from `V5` to `V6`), always configure an explicit `.target(MigrationVersion.fromVersion("6"))` on the intermediate `Flyway` builder. Without `.target(...)`, adding `V7`, `V8`, or later migrations in another branch causes the intermediate test to execute all newer migrations too and fail CI when merging to `develop` or `main` (`expected: <1> but was: <2>`).
2. **Never modify already-applied migration files (`V1`–`V7`):**
   Flyway validates script checksums at startup (`FlywayValidateException: Migration checksum mismatch`). Any schema adjustment for future work must be added as a new monotonically numbered forward migration (`V8__...sql`, `V9__...sql`, etc.), leaving `V1`–`V7` untouched.
3. **Do not introduce unconfigured required Spring startup properties:**
   Keep `.github/workflows/ci.yml` and server runtime configuration working when merging features. Do not add new required environment-backed Spring properties that throw on blank values during `BackendApplicationTests` / CI unless `.github/workflows/ci.yml` and deployment configuration explicitly supply them; derive or reuse existing configured keys (for example, via `EmailEncryptionService` / `EmailHmacProperties`) when appropriate.
4. **Reproduce the Linux CI PostgreSQL stages locally before merging to `main`:**
   On Windows with PostgreSQL 18 on `PATH`, run both stage scripts mirroring `backend/scripts/test-postgres-ci.sh`:
   ```powershell
   powershell -ExecutionPolicy Bypass -File backend\scripts\test-stage2d-postgres.ps1
   powershell -ExecutionPolicy Bypass -File backend\scripts\test-stage2e-postgres.ps1
   ```
   Then run the remaining backend test suite against a disposable PostgreSQL 18 database and verify frontend checks (`npm test`, `npx tsc --noEmit`, `npm run lint`, `npm run build`).

## 8. Request and WebSocket flow

Current HTTP flow:

```text
Browser
  -> Next.js App Router / Node.js route handlers
  -> Spring Boot REST API
  -> PostgreSQL
```

The Next.js BFF makes same-origin browser routes, validates CSRF/Origin for unsafe requests, then forwards the JWT server-side to Spring.

Target WebSocket flow:

```text
Browser -> WSS -> Spring STOMP/WebSocket -> PostgreSQL
```

No working STOMP endpoint, broker configuration, message handler, destination contract, or client is present. Do not treat the declared WebSocket dependency as implementation evidence.

## 9. Contribution workflow

1. Inspect `git status` and the current branch (`dev`).
2. Read the relevant assignment and engineering documents.
3. Create a focused branch.
4. Implement only the approved scope.
5. Add focused unit/integration tests.
6. Run the smallest relevant test set, then build/type/lint checks as appropriate — including `backend\scripts\test-stage2d-postgres.ps1` and `backend\scripts\test-stage2e-postgres.ps1` when touching database entities, repositories, security, or Flyway tests.
7. Update maintained documentation and traceability for real implementation evidence.
8. Run `git diff --check`.
9. Open a pull request against the maintainer-confirmed integration branch; `dev` versus the CI `develop` trigger mismatch remains unresolved.
10. Obtain review and explicit commit/push approval before Git history changes when project rules require it.

Never modify CI/CD, deployment scripts, hosting, infrastructure, environment files, secrets, or migrations as part of an ordinary feature pull request.

Before a pull request, review:

- No credentials or private values are in source or logs.
- No real NIC, phone, medical, or personal data is used.
- Sensitive fields are not exposed in responses or logs.
- Customer ownership and role authorization are server-side.
- Frontend route protection does not replace backend authorization.
- Database schema, entities, migrations, and documentation agree.
- Tests cover the approved behavior, not only build success.

## 10. Testing expectations

Minimum review coverage by work area:

- Authentication: invalid credentials, duplicate registration, lockout boundaries, logout/revocation, role denial.
- Booking: capacity, cutoff, estimate formula, concurrent final slot, number non-reuse, cancellation, and retention.
- Privacy: CUSTOMER ownership, DOCTOR-only clinical access, and MANAGER/ADMIN denial.
- Encryption: synthetic plaintext/ciphertext/HMAC, key handling, and no sensitive logs.
- WebSockets: connection, subscription, message authorization, reconnect, payload limits, and read-only ended rooms.
- Frontend: validation errors, loading, error, empty, responsive, and direct-route access states.
- Database: constraints, migration compatibility, and local fictional seed data.

The assignment requires at least 30 documented cases. Record setup, action, expected result, actual result, execution method, and pass/fail/blocked/not-run. Do not mark an unrun or blocked case as passing.

## 11. Known blockers

- Most healthcare domain workflows are not implemented.
- No STOMP server/client or realtime authorization exists.
- Backend resource ownership and clinical-data privacy enforcement are incomplete.
- Full-field personal/medical encryption and NIC HMAC are incomplete.
- Live deployment, HTTPS/WSS, proxy routing, and database connectivity are unverified.
- Assignment test/delivery evidence is incomplete.
- The actual live group contribution evidence and 60 meaningful commits are not verified.
- The 5 December 2026 deadline freezes live-system or repository changes until results are released.

Use [implementation-roadmap.md](engineering/implementation-roadmap.md), [requirements-traceability.md](engineering/requirements-traceability.md), and [progress.md](engineering/progress.md) for current planning evidence.
