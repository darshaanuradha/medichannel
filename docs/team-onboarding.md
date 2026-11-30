# MediChannel Team Onboarding and Collaboration Guide

**Rescan date:** 30 November 2026
**Repository state at rescan:** `dev` branch, clean worktree
**Scope:** Accurate setup, run, test, and contribution guidance from the current repository.

This guide documents verified source behavior. It does not claim that placeholder pages, database tables, or declared dependencies are complete assignment features.

## 1. Team and requirements context

MediChannel is a hospital channelling and appointment management project built with:

- Next.js, React, and TypeScript frontend
- Spring Boot, Java, REST, and a declared WebSocket dependency backend
- PostgreSQL with Flyway migrations
- Git and GitHub Actions

The selected assignment authority is `docs/assignment/assignment-specification.md`. The Section 15 deployment target uses Neon/Supabase PostgreSQL, three AWS EC2 API/WebSocket servers, and Vercel for Next.js. This is different from the conflicting Render/Railway API target in DEP-002 and the DOCX. The existing CI/CD and AWS deployment configuration is protected and has not been changed.

The canonical authenticated roles are `CUSTOMER`, `DOCTOR`, `MANAGER`, and `ADMIN`; public Guest is unauthenticated. Frontend route names currently use patient/staff labels for CUSTOMER/MANAGER and must not be silently renamed.

## 2. Pristine clone and branch setup

Prerequisites:

- Git
- Node.js 24 for the CI-matched toolchain
- npm
- JDK 25
- PostgreSQL 14 or newer for source compatibility
- Visual Studio Code

Clone and enter the repository:

```bash
git clone <repository-url> MediChannel
cd MediChannel
git status --short --branch
git fetch --all --prune
git switch dev
git pull --ff-only origin dev
```

The repository currently uses `dev` and `main`; GitHub Actions also declares `develop` and `main`. Treat `develop` as a branch-name mismatch until the maintainers confirm branch policy. Do not create or merge branches that bypass maintainer approval.

Create a feature branch from the agreed integration branch:

```bash
git switch -c feature/<short-name>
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
.github/workflows/ci.yml  Protected CI/CD workflow
```

## 4. Frontend setup and commands

From `frontend/`:

```bash
npm ci
npm run dev
```

The normal development server is Next.js on port 3000.

Use the existing server-only environment variables for authentication integration:

- `MEDICHANNEL_BACKEND_URL`
- `MEDICHANNEL_PUBLIC_ORIGIN`
- `MEDICHANNEL_DEMO_HTTP`
- `AUTH_COOKIE_SECURE`

Copy only the documented placeholder template if a maintainer instructs you to configure local development. Never add backend secrets or JWT private keys to `NEXT_PUBLIC_*` variables. Never print, commit, or share secret values.

Frontend checks:

```bash
npm test
npx tsc --noEmit
npm run lint
npm run build
```

`npm test` runs 68 currently recorded Vitest cases across 3 files in the focused mocked suite. These tests do not prove browser flows or a live backend.

Frontend behavior:

- Public and authentication route groups are under `frontend/app/(public)` and `frontend/app/(auth)`.
- Patient, doctor, staff, and admin route groups map to their role layouts.
- Login, registration, logout, current-user, CSRF, and CRUD requests use Next.js Node.js route handlers.
- The server-side BFF forwards authenticated requests to Spring Boot and stores the JWT in an HTTP-only cookie.
- Several patient, doctor, staff, and admin healthcare pages remain placeholders or static dashboards.
- The CRUD page is a demonstration, not a MediChannel assignment workflow.

## 5. Backend setup and commands

The backend uses Java 25 and Spring Boot 4.1.2. Use the Maven wrapper:

```powershell
Set-Location backend
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

On a non-Windows shell:

```bash
cd backend
./mvnw clean verify
./mvnw spring-boot:run
```

Required local runtime inputs include database URL, database credentials, email AES key, email HMAC key, and RSA JWT key pair. Inject them through the process environment or a maintainer-approved local secret mechanism. The repository `.env.example` is a variable-name example only.

Do not use the tracked database-password fallback. Do not run migrations or start the application against an unknown database until the database URL and target are confirmed.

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

## 6. Local PostgreSQL and Flyway

Create only a disposable local development database using fictional test data:

```sql
CREATE DATABASE medichannel_dev;
```

Configure `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` for that database. The application uses:

- Hibernate `ddl-auto=validate`
- Flyway at `classpath:db/migration`
- Flyway migrations V1-V5 in the current repository

Inspect the database only with maintainer-approved local credentials:

```sql
SELECT version, success, script
FROM flyway_schema_history
ORDER BY installed_rank;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public';
```

Never run migrations against production or a shared database without explicit approval. Never edit an existing migration to repair a deployed database. New migrations require compatibility, existing-data impact, rollout, and recovery review.

Verified local evidence previously reached V1-V5 with zero users in `medichannel_dev`, but that evidence does not establish other environments or current records.

## 7. Request and WebSocket flow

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

## 8. Contribution workflow

1. Inspect `git status` and the current branch.
2. Read the relevant assignment and engineering documents.
3. Create a focused branch.
4. Implement only the approved scope.
5. Add focused unit/integration tests.
6. Run the smallest relevant test set, then build/type/lint checks as appropriate.
7. Update maintained documentation and traceability for real implementation evidence.
8. Run `git diff --check`.
9. Open a pull request against the agreed integration branch.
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

## 9. Testing expectations

Minimum review coverage by work area:

- Authentication: invalid credentials, duplicate registration, lockout boundaries, logout/revocation, role denial.
- Booking: capacity, cutoff, estimate formula, concurrent final slot, number non-reuse, cancellation, and retention.
- Privacy: CUSTOMER ownership, DOCTOR-only clinical access, and MANAGER/ADMIN denial.
- Encryption: synthetic plaintext/ciphertext/HMAC, key handling, and no sensitive logs.
- WebSockets: connection, subscription, message authorization, reconnect, payload limits, and read-only ended rooms.
- Frontend: validation errors, loading, error, empty, responsive, and direct-route access states.
- Database: constraints, migration compatibility, and local fictional seed data.

The assignment requires at least 30 documented cases. Record setup, action, expected result, actual result, execution method, and pass/fail/blocked/not-run. Do not mark an unrun or blocked case as passing.

## 10. Known blockers

- Most healthcare domain workflows are not implemented.
- No STOMP server/client or realtime authorization exists.
- Backend resource ownership and clinical-data privacy enforcement are incomplete.
- Full-field personal/medical encryption and NIC HMAC are incomplete.
- Live deployment, HTTPS/WSS, proxy routing, and database connectivity are unverified.
- Assignment test/delivery evidence is incomplete.
- The actual live group contribution evidence and 60 meaningful commits are not verified.
- The 5 December 2026 deadline freezes live-system or repository changes until results are released.

Use [implementation-roadmap.md](engineering/implementation-roadmap.md), [requirements-traceability.md](engineering/requirements-traceability.md), and [progress.md](engineering/progress.md) for current planning evidence.
