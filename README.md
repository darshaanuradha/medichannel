# MediChannel

**Audit status: 28 November 2026.** This repository contains a Next.js/Spring Boot foundation, authentication flow, and CRUD demonstration; most healthcare workflows in the assignment are not implemented. This README separates current source evidence from assignment targets. A route, SQL table, dependency, or CI step does not by itself prove a working feature.

## Requirements authority

The user selected the populated [assignment specification](docs/assignment/assignment-specification.md) as the requirements authority for this audit. For deployment, Section 15 (three AWS EC2 API servers) was selected over the Markdown's conflicting DEP-002 row and the original [DOCX brief](docs/IT404050%20Assignment%202%20-%20MediChannel%20Brief.docx) (both name Render/Railway). The decision is recorded in [decision-log.md](docs/engineering/decision-log.md); neither assignment source has been rewritten.

## Current verified implementation

| Area | Source-backed status |
|---|---|
| Backend | Spring Boot health/database-health, CRUD-test REST, and authentication routes are implemented. Stateless JWT authentication protects the implemented routes; unmatched routes are denied. Healthcare domain APIs and STOMP handlers remain absent. |
| Frontend | Next.js App Router includes connected login, registration, logout, session, CSRF, and bounded CRUD BFF routes. Protected role layouts verify the backend session; several healthcare views remain placeholders and dashboard values are static. |
| Database | Flyway V1-V5 define the CRUD table, 14 domain tables, canonical role constraint, lock-expiry column, and token-revocation table. Three entities are mapped: CRUD records, users, and revoked tokens. Read-only verification recorded V1-V5 up to date on local `medichannel_dev` on 28 November 2026; other environments remain unverified. |
| Security | Spring JWT authentication/route authorization and Next.js CSRF/Origin checks protect implemented paths. Backend resource ownership and clinical-data privacy policies are not implemented. The temporary HTTP demo mode does not protect credentials or session tokens in transit; do not use real user or patient data. |
| WebSockets | A dependency is declared, but no STOMP broker, message handlers, client, or authorization was found. |

Use the [current-state report](docs/engineering/current-state.md) and [requirements traceability](docs/engineering/requirements-traceability.md) for detailed evidence and assignment statuses.

## Architecture and verified technologies

**Assignment target:** Next.js frontend, Spring Boot REST/WebSockets backend, PostgreSQL.
**Current source:** Browser requests use same-origin `/api/v1` Next.js route handlers; the server-side BFF forwards the implemented authentication and CRUD requests to Spring Boot using runtime `MEDICHANNEL_BACKEND_URL`. No Next.js rewrite is required for these routes.

| Component | Version/evidence |
|---|---|
| Next.js | 16.4.6 |
| React | 19.3.0 |
| TypeScript | 5.x |
| Tailwind CSS | 4.3.3 |
| Spring Boot | 4.1.2 |
| Java | 25 |
| Node.js in CI | 24 |
| PostgreSQL | Driver/configuration target is PostgreSQL. PostgreSQL 18.6 is developer-provided and was not independently verified against a database. |
| Flyway | Enabled for `classpath:db/migration`; source contains V1 and V2. |

More detail is in [architecture.md](docs/engineering/architecture.md).

## Repository map

```text
backend/                         Spring Boot source, properties, Flyway migrations, focused authentication/security tests
database/schema.sql              Standalone domain schema
docs/assignment/                 Selected assignment specification
docs/engineering/                Architecture, current state, roadmap, progress, decisions, debt, reports
frontend/app/                    Next.js App Router pages/layouts
frontend/components/             Shared UI
frontend/lib/api.ts               Shared fetch helper (currently used by CRUD demo)
.github/workflows/ci.yml          Protected CI and automatic deployment workflow
```

## Local frontend development

From `frontend/`, install locked dependencies and run the frontend:

```bash
npm ci
npm run dev
```

Available configured frontend checks are:

```bash
npm test
npx tsc --noEmit
npm run lint
npm run build
```

These are frontend unit, type, lint, and build checks; they do not prove deployment routing, live API behavior, or assignment healthcare workflows.

### Backend/database caution

The backend references `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. The tracked Spring properties file contains an inline password fallback; its value is intentionally not documented. Do not run the backend or migrations as part of this audit. Resolve the fallback through an approved secret-safe configuration and confirm the intended database before any database operation. The local database name, PostgreSQL version, and Flyway history remain unverified; see the [database verification report](docs/engineering/database-verification-report.md).

The frontend BFF uses server-only runtime `MEDICHANNEL_BACKEND_URL`; never expose backend configuration through `NEXT_PUBLIC_*`. Production also requires `MEDICHANNEL_PUBLIC_ORIGIN`, the canonical browser-visible origin; it is not derived from Host or forwarded headers. Local HTTP development uses loopback with non-Secure cookies; the placeholder is in [frontend/.env.example](frontend/.env.example). The temporary HTTP demonstration requires both `MEDICHANNEL_DEMO_HTTP=true` and `AUTH_COOKIE_SECURE=false` and permits only the approved private backend URL and configured `http://18.140.113.216` public origin. Store runtime values outside the replaceable standalone deployment directory. HTTP is not suitable for real user or patient data; HTTPS and Secure cookies remain required. The protected workflow still supplies the obsolete, unused `NEXT_PUBLIC_API_URL=/api/v1` build value and is intentionally unchanged.

## API routes found in source

Base prefix: `/api/v1`. These routes are present in application source; live runtime availability was not tested.

| Routes | Description |
|---|---|
| `GET /health`, `GET /db-health` | Backend and database health checks |
| `POST /auth/login`, `POST /auth/register`, `GET /auth/me`, `POST /auth/logout` | Authentication lifecycle |
| `POST`, `GET /crud-tests`; `GET`, `PUT`, `DELETE /crud-tests/{id}` | Authenticated CRUD demonstration |

No MediChannel healthcare endpoints or complete global error/status contract were found. Do not infer the assignment API from the SQL schema or UI routes.

## Database source notes

V1 creates `crud_test_records`. V2 and `database/schema.sql` describe the same 14 domain tables and 11 explicit indexes; V3-V5 add authentication-related schema changes not yet reflected in `database/schema.sql`. The standalone schema does not include V1's CRUD-test table. The domain schema still conflicts with the selected assignment on online-session room nullability, lifecycle statuses, booking invariants, and history retention. Prior read-only verification recorded local `medichannel_dev` at V1-V5 with no migration run during verification; it does not establish other environments or implement domain behavior.

See [database-verification-report.md](docs/engineering/database-verification-report.md) for the read-only verification limitation and source comparison.

## CI/CD and deployment — protected

The existing GitHub Actions workflow is not modified by this audit. It configures backend Maven verification with a PostgreSQL service and frontend Node.js setup, TypeScript checking, lint, build, and artifact preparation. It triggers on pull requests and pushes to `develop` and `main`; deployment runs after successful jobs on a push to `main`.

The selected assignment target requires free services: PostgreSQL on Neon/Supabase, API/WebSockets on three AWS EC2 servers, and frontend on Vercel. The existing workflow deploys backend/frontend artifacts to AWS hosts and does not provision PostgreSQL or deploy the frontend to Vercel. Live URLs, database connectivity, TLS/WSS, proxy routing, and recent deployment success are **unverified**. Do not replace, disable, or modify CI/CD, hosting, infrastructure, deployment secrets, or branch workflows without explicit user approval and a documented risk/rollback plan.

The checked-out branch and project README convention use `dev`; the workflow uses `develop`. This discrepancy is recorded for maintainer confirmation, not changed here.

## Assignment status, tests, and next work

No full MediChannel assignment requirement is recorded as **COMPLETED AND VERIFIED**. Authentication, cookie/CSRF handling, email encryption/HMAC, and JWT revocation have partial implementation and focused tests; they do not establish healthcare ownership/privacy or the full assignment. The traceability matrix tracks 58 requirements: 0 completed and verified, 17 partially implemented, 33 not implemented, and 8 blocked. The repository records 148 passing backend tests and 68 passing frontend unit tests, but no assignment-compliant 30-case evidence report or healthcare domain test suite. CI configuration does not prove a recent remote workflow run.

The assignment deadline is **5 December 2026** and prohibits repository/live-system changes after that date until results are released.

**Recommended next task:** implement and test backend ownership/privacy enforcement before exposing healthcare APIs. The approved HTTP demo configuration is source support only; production systemd and Nginx routing have not been changed or verified.

## Maintained documentation

- [Architecture](docs/engineering/architecture.md)
- [Current state](docs/engineering/current-state.md)
- [Implementation roadmap](docs/engineering/implementation-roadmap.md)
- [Progress](docs/engineering/progress.md)
- [Decision log](docs/engineering/decision-log.md)
- [Technical debt](docs/engineering/technical-debt.md)
- [Requirements traceability](docs/engineering/requirements-traceability.md)
- [Database verification](docs/engineering/database-verification-report.md)
- [Team onboarding and collaboration guide](docs/team-onboarding.md)
- [Five-person work allocation](docs/engineering/team-work-allocation.md)
