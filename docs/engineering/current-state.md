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
- `SecurityConfig` uses stateless JWT authentication, allows login and health checks publicly, restricts the CRUD demonstration to the four canonical roles, and denies unmatched routes. No MediChannel domain endpoints exist yet; assignment-specific ownership and clinical-data authorization are therefore not implemented. CSRF, form login, and HTTP Basic are disabled.
- `GlobalExceptionHandler` maps broad runtime exceptions to 404; do not treat it as a complete API error contract.
- A Spring-managed BCrypt `PasswordEncoder` with strength 12, an RS256 `JwtService`, an email HMAC-SHA256 helper, and `POST /api/v1/auth/login` are implemented. Issued JWTs have unique random `jti` values. The JWT filter validates tokens and checks server-side revocation before authenticating; `POST /api/v1/auth/logout` revokes only the current token ID and expiry while preserving the `Long` user-ID principal. V5 adds the revocation table but is **created, not applied**. V4 is also created but not applied for `locked_until`; the supplied database evidence predates both and does not contain either addition. The focused tests pass, but PostgreSQL persistence/concurrency and schema compatibility are unverified. Registration, AES-256-GCM field encryption, NIC HMAC, STOMP endpoint/message mapping, assignment-specific ownership enforcement, and the HTTP cookie flow remain unimplemented.
- A tracked `backend/flyway-error.txt` artifact exists. Its contents were not inspected because it may contain stack traces or connection details.

### Frontend

- `frontend/package.json` declares Next.js 16.4.6, React 19.3.0, TypeScript, and Tailwind CSS 4.3.3.
- App Router groups exist for public, auth, patient, doctor, staff, and admin pages. Shared layouts and components are present.
- The CRUD demonstration is the only connected domain flow using `frontend/lib/api.ts`.
- Login/register controls are not connected to authentication. Role pages are not protected by a server authorization flow; several screens are placeholders and dashboard figures are static.
- No frontend test runner or frontend behavior tests are declared.

### Database source (not live state)

- V1 defines one CRUD table. V2 and `database/schema.sql` describe the same 14 domain tables and 11 explicit indexes; the standalone schema omits V1's CRUD table. V3 (canonical role constraint), V4 (`locked_until`), and V5 (revoked-token records) have been created but not applied by this task.
- The CRUD-test table, `users`, and the new `revoked_tokens` table have JPA entity/repository mappings; other domain tables remain unmapped. The supplied database evidence predates V4/V5 and does not establish that either column/table exists in the current database. No live database compatibility check was performed.
- `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` are referenced by backend properties. No profile-specific Spring configuration file was found. The tracked properties file has an inline password fallback; its value is not recorded here.
- The user reports a successful local PostgreSQL 18.6 read-only connection; supplied query outputs report successful V1/V2 history and zero users at query time. Copilot did not establish that connection or independently verify those outputs. Copilot inspected the supplied schema-only dump as a file and compared it with V1/V2; the structures match, but the dump's origin/capture time and currentness were not independently verified. V3 and V4 are created but not applied; no database update is claimed, and current database state remains unverified. The dump contains no row data. See the [database verification report](./database-verification-report.md).

## Assignment compliance snapshot

| Area | Status | Evidence summary |
|---|---|---|
| Health and CRUD foundation | PARTIALLY IMPLEMENTED | Real source paths exist; no application tests were run for this audit. |
| Authentication, roles, ownership, and privacy | PARTIALLY IMPLEMENTED | Login, canonical-role JWT issuance, revocation-aware filtering, logout, route authorization, and lockout logic have focused unit coverage. Registration, domain ownership/privacy enforcement, PostgreSQL integration, and V4/V5 application/verification remain incomplete. |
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
- The only discovered application-context test is `BackendApplicationTests.contextLoads`; it was not run. On 28 November 2026, `Set-Location backend; .\mvnw.cmd clean '-Dtest=AuthenticationServiceTest,JwtServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest' test` passed 45 tests (0 failures/errors/skips). These are focused unit tests; they do not verify PostgreSQL persistence, actual concurrent logins, HTTP integration, or application startup.
- V4 is **created, not applied**. No Flyway command, database connection, SQL execution, or data change occurred for the lockout task. The pessimistic lock/transaction annotations were inspected in unit tests, but a PostgreSQL concurrency test was not performed.
- On 28 November 2026, `Set-Location backend; .\mvnw.cmd clean '-Dtest=JwtServiceTest,JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,AuthenticationServiceTest,RevokedTokenServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest' test` passed 76 tests (0 failures/errors/skips). The MVC test slice started, but no full backend startup, database connection, Flyway execution, or PostgreSQL integration/concurrency test occurred. V5 is **created, not applied**.
- No frontend unit, integration, or browser tests were found.
- CI configuration is evidence of intended checks, not evidence that those checks passed in a recent run.

See [requirements traceability](./requirements-traceability.md), [architecture](./architecture.md), [technical debt](./technical-debt.md), and the [implementation roadmap](./implementation-roadmap.md) for requirement details and next work.
