# MediChannel

**Audit status: 28 November 2026.** This repository contains a Next.js/Spring Boot foundation, authentication flow, and CRUD demonstration; most healthcare workflows in the assignment are not implemented. This README separates current source evidence from assignment targets. A route, SQL table, dependency, or CI step does not by itself prove a working feature.

MediChannel is a university project targeting a healthcare appointment and channelling system. The current source is a partial foundation, not a complete implementation of the assignment.

**Start here:** [Windows developer onboarding](docs/team-onboarding.md) · [Local configuration and secrets](docs/local-development-secrets.md) · [Architecture and current state](docs/engineering/architecture.md) · [Deployment overview](docs/deployment-overview.md)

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

```mermaid
flowchart LR
    Browser[Browser]
    Next[Next.js App Router and Node.js BFF]
    Spring[Spring Boot REST API]
    DB[(PostgreSQL)]
    STOMP[Target STOMP over WebSocket]
    Browser --> Next
    Next -->|"Implemented auth and CRUD calls"| Spring
    Spring --> DB
    Browser -. "Target only; not implemented" .-> STOMP
```

| Component | Version/evidence |
|---|---|
| Next.js | 16.4.6 |
| React | 19.3.0 |
| TypeScript | 5.x |
| Tailwind CSS | 4.3.3 |
| Spring Boot | 4.1.2 |
| Java | 25 in the Maven project and CI |
| Maven | Wrapper distribution 3.10.0; use `backend/mvnw.cmd` |
| Node.js | 24 in CI; npm is not separately pinned |
| PostgreSQL | PostgreSQL 18 is the documented development baseline because CI uses it. This is not a claim about the minimum supported version. |
| Flyway | Enabled for `classpath:db/migration`; source contains V1-V5. |

More detail is in [architecture.md](docs/engineering/architecture.md).

## Repository map

```text
backend/                         Spring Boot source, properties, Flyway migrations, focused authentication/security tests
backend/run-local.ps1            Local launcher; loads backend/.env and local keys
database/schema.sql              Standalone domain schema
docs/assignment/                 Selected assignment specification
docs/engineering/                Architecture, current state, roadmap, progress, decisions, debt, reports
docs/                            Onboarding, local secrets, and deployment documentation
frontend/app/                    Next.js App Router pages/layouts
frontend/components/             Shared UI
frontend/lib/api.ts               Shared fetch helper (currently used by CRUD demo)
.github/workflows/ci.yml          Protected CI and automatic deployment workflow
```

## Local development

Follow the [Windows developer onboarding guide](docs/team-onboarding.md) before starting either application. It documents the current environment files, safe local database setup, launcher behavior, and account limitations. Do not start the backend until you have verified that its configured database is your own local development database.

The frontend template is [frontend/.env.example](frontend/.env.example); Next.js reads local environment files from the frontend project directory. The backend template is [backend/.env.example](backend/.env.example); Spring Boot itself does not load `.env`, while the repository's `backend/run-local.ps1` explicitly loads `backend/.env`.

Local cryptographic key storage and the existing key-generation procedure are documented in [Local development secrets](docs/local-development-secrets.md).

Available frontend checks are `npm test`, `npx tsc --noEmit`, `npm run lint`, and `npm run build`, run from `frontend/`. Backend verification uses `.\mvnw.cmd clean verify` from `backend/`. These checks do not prove live deployment or assignment healthcare workflows.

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

The checked-out development branch is `dev`. The protected workflow triggers on `develop` and `main`; this mismatch requires maintainer review and is not changed here. The selected assignment target and existing AWS deployment workflow differ. Neither the live deployment nor its runtime configuration is verified. See the [deployment overview](docs/deployment-overview.md); do not change CI/CD, hosting, infrastructure, deployment secrets, or branch workflows without explicit approval.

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
