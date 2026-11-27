# MediChannel Current State

**Review date:** 28 November 2026
**Requirements authority:** The user selected the populated [`assignment-specification.md`](../assignment/assignment-specification.md) for this audit and selected its Section 15 deployment target over its conflicting DEP-002 row and the original DOCX. See the [decision log](./decision-log.md).
**Evidence boundary:** Repository/source/configuration was inspected. The user supplied a schema-only PostgreSQL dump and outputs from a successful local read-only connection. Copilot inspected the dump as a file and compared it with source SQL, but did not connect to PostgreSQL or independently verify the dump's origin/capture time, a production endpoint, or a live user journey.

## Status vocabulary

- **COMPLETED AND VERIFIED** — acceptance criteria are implemented and backed by relevant executed verification.
- **IMPLEMENTED BUT NOT VERIFIED** — implementation exists, but required tests or runtime evidence are absent.
- **PARTIALLY IMPLEMENTED** — some behavior exists; material acceptance criteria remain incomplete.
- **NOT IMPLEMENTED** — no relevant working behavior was found.
- **BLOCKED** — required access, evidence, or a decision is unavailable.
- **NOT APPLICABLE** — the requirement does not apply.

## Verified implementation

### Backend

- Maven configuration declares Java 25 and Spring Boot 4.1.2.
- `HealthController` provides health and database-health routes under `/api/v1`.
- The CRUD demonstration has controller, service, repository, entity, DTOs, request validation, and CRUD routes.
- Flyway source includes V1 for `crud_test_records` and V2 for MediChannel tables; JPA is configured to validate mapped entities.
- `SecurityConfig` permits all requests and disables CSRF, form login, and HTTP Basic. Authentication, role authorization, and ownership checks are absent.
- `GlobalExceptionHandler` maps broad runtime exceptions to 404; do not treat it as a complete API error contract.
- A Spring-managed BCrypt `PasswordEncoder` with strength 12, an RS256 `JwtService`, an email HMAC-SHA256 helper, and a login credential-verification service are implemented and unit tested. The service uses the HMAC lookup and BCrypt, rejects unknown/inactive/locked accounts with a generic error, and returns only the user ID. No login controller, JWT issuance from login, role mapping/authorization, or lockout counter/expiry handling is implemented. No registration flow, AES-256-GCM field encryption, NIC HMAC flow, STOMP endpoint/message mapping, ownership checks, or HTTP cookie flow was found in backend source.
- A tracked `backend/flyway-error.txt` artifact exists. Its contents were not inspected because it may contain stack traces or connection details.

### Frontend

- `frontend/package.json` declares Next.js 16.4.6, React 19.3.0, TypeScript, and Tailwind CSS 4.3.3.
- App Router groups exist for public, auth, patient, doctor, staff, and admin pages. Shared layouts and components are present.
- The CRUD demonstration is the only connected domain flow using `frontend/lib/api.ts`.
- Login/register controls are not connected to authentication. Role pages are not protected by a server authorization flow; several screens are placeholders and dashboard figures are static.
- No frontend test runner or frontend behavior tests are declared.

### Database source (not live state)

- V1 defines one CRUD table. V2 and `database/schema.sql` describe the same 14 domain tables and 11 explicit indexes; the standalone schema omits V1's CRUD table. V3 has been created to replace only `users_role_check` with the canonical uppercase role set; it was not applied by this task.
- The CRUD-test table and `users` have JPA entity/repository mappings; other domain tables remain unmapped. The `User` mapping has not been verified against a live database, and its presence does not implement authentication behavior.
- `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` are referenced by backend properties. No profile-specific Spring configuration file was found. The tracked properties file has an inline password fallback; its value is not recorded here.
- The user reports a successful local PostgreSQL 18.6 read-only connection; supplied query outputs report successful V1/V2 history and zero users at query time. Copilot did not establish that connection or independently verify those outputs. Copilot inspected the supplied schema-only dump as a file and compared it with V1/V2; the structures match, but the dump's origin/capture time and currentness were not independently verified. V3 is a created migration file only; no database update is claimed, and current database state remains unverified. The dump contains no row data. See the [database verification report](./database-verification-report.md).

## Assignment compliance snapshot

| Area | Status | Evidence summary |
|---|---|---|
| Health and CRUD foundation | PARTIALLY IMPLEMENTED | Real source paths exist; no application tests were run for this audit. |
| Authentication, roles, ownership, and privacy | PARTIALLY IMPLEMENTED | Credential verification exists in a backend service, but no login controller, JWT issuance from login, role authorization, ownership enforcement, or clinical-data privacy boundary exists. |
| Booking, sessions, and lifecycle | NOT IMPLEMENTED | No domain API/service/entity; SQL is only partial schema support. |
| Medical records, encryption, and payment behavior | NOT IMPLEMENTED | Schema fields/tables exist; service and cryptographic behavior do not. |
| WebSockets, chat, and notifications | NOT IMPLEMENTED | No broker, handlers, client, or authorization. |
| Frontend healthcare workflows | NOT IMPLEMENTED | Route shells and static views exist, but no assignment healthcare workflow is connected; CRUD demo is separate. |
| Supplied dump/source structural reconciliation | COMPLETED | Copilot compared the user-supplied schema-only dump with V1/V2 and found a structural match; this does not verify the dump's origin, capture time, or runtime behavior. |
| Direct Copilot database verification | BLOCKED | Copilot did not connect to PostgreSQL. User-supplied local query outputs report successful V1/V2 history and zero users at query time; current data in other tables and other environments is not established. |
| Live deployment, TLS, and API routing | BLOCKED | Workflow configuration is present; runtime URLs and behavior were not checked. |
| Assignment 30-case test evidence | NOT IMPLEMENTED | One backend context-load test exists; no 30-case evidence or domain test suite was found. |
| External assignment submission evidence | BLOCKED | Report, live accounts, confidential form, slides, recording, and submission status require external verification. |

No assignment requirement is recorded as **COMPLETED AND VERIFIED** based on this source-only review.

## CI/CD and Git evidence

- `.github/workflows/ci.yml` configures backend Maven `clean verify` with a PostgreSQL service, and frontend Node.js 24 setup, TypeScript checking, lint, and production build.
- The workflow is configured for pushes and pull requests on `develop` and `main`. Its deployment job runs only after successful backend/frontend jobs on a push to `main`.
- Current checkout is `dev`; the README's `dev`/`main` workflow therefore differs from CI's `develop`/`main` triggers. This is documented, not changed.
- The workflow and hosting configuration are protected. Configured jobs do not prove a successful recent run or a live deployment.

## Verification limitations

- Copilot did not perform a PostgreSQL catalog inspection or execute SQL. The user supplied outputs from a successful local read-only session and a schema-only dump that Copilot compared with source SQL. No SQL write, Flyway execution, backend startup, or deployment test was performed.
- The only discovered application-context test is `BackendApplicationTests.contextLoads`; it was not run. Focused authentication, HMAC, BCrypt, and JWT unit tests passed on 28 November 2026, but do not verify database persistence or HTTP integration.
- No frontend unit, integration, or browser tests were found.
- CI configuration is evidence of intended checks, not evidence that those checks passed in a recent run.

See [requirements traceability](./requirements-traceability.md), [architecture](./architecture.md), [technical debt](./technical-debt.md), and the [implementation roadmap](./implementation-roadmap.md) for requirement details and next work.
