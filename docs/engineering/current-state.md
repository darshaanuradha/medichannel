# MediChannel Current State

**Review date:** 30 November 2026
**Requirements authority:** The user selected the populated [`assignment-specification.md`](../assignment/assignment-specification.md) for this audit and selected its Section 15 deployment target over its conflicting DEP-002 row and the original DOCX. See the [decision log](./decision-log.md).
**Evidence boundary:** Repository/source/configuration was inspected. On 28 November 2026, Copilot directly verified local `medichannel_dev` at `localhost:5432` using read-only PostgreSQL catalog queries; V1–V5 succeeded and the `users` table had zero rows at query time. No user fields were selected, and no database write or bootstrap execution occurred. The user-supplied schema-only dump was also compared with source SQL; its origin/capture time, other environments, production endpoints, and live user journeys remain unverified.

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
- Flyway source includes V1-V6; V6 was applied and verified only on the fresh disposable PostgreSQL instance used by Stage 2D.1. It remains unverified on local `medichannel_dev` and every shared or production database. JPA is configured to validate mapped entities. Five entities are mapped: CRUD records, users, revoked tokens, staff activation codes, and audit logs. `User` maps V6 `account_status` as a string enum and does not map the legacy `active` column; the V6 trigger remains responsible for keeping that column consistent. No migration file was changed.
- `SecurityConfig` uses stateless JWT authentication, allows login/registration and health checks publicly, protects `/auth/me` and logout, restricts the CRUD demonstration to the four canonical roles, and denies unmatched routes. Stage 2C adds ADMIN-only staff account creation/listing; assignment healthcare endpoints, resource ownership, and clinical-data authorization are still not implemented. Spring CSRF, form login, and HTTP Basic are disabled; unsafe browser requests are protected by the Next.js BFF's CSRF and Origin checks.
- `GlobalExceptionHandler` maps broad runtime exceptions to 404; do not treat it as a complete API error contract.
- A Spring-managed BCrypt `PasswordEncoder` with strength 12, an RS256 `JwtService`, email HMAC-SHA256 lookup, five-failure/15-minute lockout, JWT ID revocation, and login/logout/register endpoints are implemented. Public registration accepts email/password only, always assigns `CUSTOMER`, and the shared user-creation service now explicitly creates accounts as `ACTIVE`; the first-ADMIN bootstrap likewise creates `ACTIVE` accounts. Login rejects `PENDING_ACTIVATION` and `DEACTIVATED` accounts with the existing generic credential error. These status changes passed focused unit/MVC tests on 30 November 2026; no database or migration was accessed for that work. The opt-in first-ADMIN bootstrap uses protected environment inputs and a PostgreSQL advisory lock; it is unit-tested but was not run. The Next.js BFF connects login/register/logout/me and CSRF flows, stores the JWT in an HTTP-only cookie, validates Origin/CSRF for writes, and forwards the token server-side. Synthetic local registration/login, `/me`, logout, and revoked-token rejection were previously verified. No password-change flow, NIC/phone validation, healthcare ownership enforcement, or STOMP endpoint/message mapping exists. Do not claim existing/live patient or account data is encrypted.
- Stage 2B established standalone versioned activation-code HMAC-SHA-256 with constant-time verification, AES-256-GCM staff display-name encryption bound to user ID and field, and purpose-separated rate-limit-scope HMAC-SHA-256. Each uses a separately configured 32-byte key ring, and startup rejects key material reused with other cryptographic purposes, including email encryption/HMAC; key values are supplied through environment configuration and local file loading, not source. Four focused test classes passed 16 tests on 30 November 2026, and the local PowerShell launcher parsed successfully. Stage 2C integrates activation HMAC and display-name encryption into staff creation; activation persistence lifecycle and rate limiting remain incomplete.
- Stage 2C integrates those foundations into ADMIN-only staff creation/listing. It persists PENDING_ACTIVATION DOCTOR/MANAGER users, encrypts the display name with the generated user ID, persists only the activation HMAC/version, and writes a transactional creation audit record. Creation/listing return no-store DTOs; ADMIN responses contain normalized plaintext email as explicitly selected by the user. The final focused/regression run passed 108 tests, including 24 Stage 2C cases, on 30 November 2026. No database or runtime application service was accessed; V6 application state remains unverified. Activation, reissue, PostgreSQL rate limiting, and JWT current-account refresh remain unimplemented; do not expose this endpoint for real operational use before the remaining security stages.
- Stage 2D adds the public staff activation endpoint. It uses email HMAC lookup and user-row pessimistic locking, then locks the outstanding activation-code row, revalidates pending staff status and code expiry/HMAC under the locks, replaces the placeholder password, activates the account, consumes the code, and writes a transactional activation audit. Focused activation/auth tests passed 80 cases on 30 November 2026.
- Stage 2D.1 adds test-only real-PostgreSQL verification. A fresh PostgreSQL 18 cluster and dedicated database were positively identified before migration; V1-V6/backfill, compatibility behavior, constraints, activation, concurrent requests, rollback injection, and authentication/authorization regressions all passed. The runner confirmed zero remaining test connections, stopped the instance, and removed its unique temporary data directory. No existing database or application/deployment configuration was accessed or changed. See the [Stage 2D.1 verification report](./runtime-validation-report.md).
- On 28 November 2026, the backend application-context test passed with synthetic test properties and globally enabled Flyway against local PostgreSQL. Flyway validated 5 migrations and reported the schema up to date; no migration ran. Spring Boot also started locally with generated in-process temporary keys; `/api/v1/health`, `/api/v1/db-health`, synthetic database-backed CUSTOMER registration/login, `/me`, logout, and revoked-token rejection were verified. No migration or schema change was executed.
- A tracked `backend/flyway-error.txt` artifact exists. Its contents were not inspected because it may contain stack traces or connection details.

### Frontend

- `frontend/package.json` declares Next.js 16.4.6, React 19.3.0, TypeScript, and Tailwind CSS 4.3.3.
- App Router groups exist for public, auth, patient, doctor, staff, and admin pages. Shared layouts and components are present.
- Login and registration are connected through Next.js Node.js route handlers to the Spring authentication API using a shared BFF helper and CSRF/Origin checks. Production Origin validation requires the canonical server-only `MEDICHANNEL_PUBLIC_ORIGIN`; it does not derive the expected origin from request or proxy headers. Shared server-side current-user lookup awaits Next.js `connection()` before reading request cookies, keeping protected-layout auth request-bound under Cache Components. Production runtime configuration remains unverified.
- CUSTOMER, DOCTOR, MANAGER, and ADMIN layouts call server-side role protection, mapped to patient, doctor, staff, and admin route names; the auth layout redirects already-authenticated users. Several healthcare screens remain empty or static placeholders and dashboard figures are hard-coded, not live system data.
- Secure cookies and `__Host-` names are the production default. An explicitly gated temporary HTTP demonstration mode is implemented for the approved private backend URL only; it uses non-prefixed, non-Secure cookies and is not suitable for real user or patient data. Local HTTP development remains limited to loopback.
- Three Vitest files contain 68 focused mocked tests for the BFF, auth routes, and CRUD forwarding. No browser-flow test suite or live-backend frontend test is declared.

### Database source and verified local instance

- V1 defines one CRUD table. V2 and `database/schema.sql` describe the same 14 domain tables and 11 explicit indexes; the standalone schema omits V1's CRUD table. V1–V5 were verified successful on local `medichannel_dev` at `localhost:5432` on 28 November 2026 using read-only Flyway/catalog queries; V3's canonical role check, V4's nullable `locked_until`, and V5's `revoked_tokens` table/index were present. Other databases/environments are not verified.
- The CRUD-test table, `users`, and `revoked_tokens` have JPA entity/repository mappings; other domain tables remain unmapped. The verified local database had zero user rows at query time. No bootstrap was executed and no database data was changed for this task.
- `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` are referenced by backend properties. No profile-specific Spring configuration file was found. The tracked properties file has an inline password fallback; its value is not recorded here.
- Copilot directly verified local `medichannel_dev` at `localhost:5432` using read-only PostgreSQL catalog queries: V1–V5 succeeded and the user count was zero at query time. The schema-only dump was separately compared with V1/V2; its origin/capture time is not independently verified and it contains no row data. Other databases and environments remain unverified. See the [database verification report](./database-verification-report.md).

## Assignment compliance snapshot

| Area | Status | Evidence summary |
|---|---|---|
| Health and CRUD foundation | PARTIALLY IMPLEMENTED | Real source paths exist; the full backend suite is recorded as passing, but CRUD is a demonstration rather than an assignment workflow. |
| Authentication, roles, ownership, and privacy | PARTIALLY IMPLEMENTED | Login, canonical-role JWT issuance, revocation-aware filtering, logout, route authorization, lockout logic, public CUSTOMER registration, first-ADMIN bootstrap, Next.js session cookies, CSRF/Origin validation, and BFF forwarding have focused tests. Synthetic local account creation/login was verified previously. Domain ownership/privacy enforcement and production runtime configuration remain incomplete/unverified. |
| Booking, sessions, and lifecycle | NOT IMPLEMENTED | No domain API/service/entity; SQL is only partial schema support. |
| Medical records, encryption, and payment behavior | PARTIALLY IMPLEMENTED | Public CUSTOMER registration invokes a transactional user-creation foundation that prepares encrypted email/HMAC values for repository persistence and has focused unit coverage; database-backed persistence is unverified. Medical-record and payment behavior remain unimplemented. |
| WebSockets, chat, and notifications | NOT IMPLEMENTED | No broker, handlers, client, or authorization. |
| Frontend healthcare workflows | NOT IMPLEMENTED | Route shells and static views exist, but no assignment healthcare workflow is connected; CRUD demo is separate. |
| Supplied dump/source structural reconciliation | COMPLETED | Copilot compared the user-supplied schema-only dump with V1/V2 and found a structural match; this does not verify the dump's origin, capture time, or runtime behavior. |
| Direct Copilot database verification | PARTIALLY COMPLETED | Read-only catalog queries verified V1–V5 and the relevant role/lockout/revocation schema on local `medichannel_dev`; the users table had zero rows at query time. Stage 2D.1 separately verified V1–V6 on a fresh disposable test cluster, which does not establish state on any existing environment. Other table data and other environments are not established. |
| Live deployment, TLS, and API routing | BLOCKED | Workflow configuration is present; runtime URLs and behavior were not checked. |
| Assignment 30-case test evidence | NOT IMPLEMENTED | Backend `clean verify` previously passed 148 tests and frontend Vitest passed 68 focused tests; no documented 30-case acceptance matrix/results or domain test suite was found. |
| External assignment submission evidence | BLOCKED | Report, live accounts, confidential form, slides, recording, and submission status require external verification. |

No full assignment requirement is recorded as **COMPLETED AND VERIFIED** based on the available source, test, and local-database evidence.

## CI/CD and Git evidence

- `.github/workflows/ci.yml` configures backend Maven `clean verify` with a PostgreSQL service, and frontend Node.js 24 setup, TypeScript checking, lint, and production build.
- The workflow is configured for pushes and pull requests on `develop` and `main`. Its deployment job runs only after successful backend/frontend jobs on a push to `main`.
- Current checkout is `dev`; the README's `dev`/`main` workflow therefore differs from CI's `develop`/`main` triggers. This is documented, not changed.
- The workflow and hosting configuration are protected. Configured jobs do not prove a successful recent run or a live deployment.

## Verification limitations

- On 28 November 2026, Copilot directly queried local `medichannel_dev` on `localhost:5432` in read-only transactions. Catalog and `information_schema` evidence verified V1–V5 success, the canonical role constraint, `locked_until`, `revoked_tokens` and its expiry index, user columns/constraints, application tables, and a zero user count. No user fields were selected. No write query or migration was executed for the ADMIN-bootstrap task; the bootstrap itself was not run.
- An earlier `BackendApplicationTests.contextLoads` attempt failed because the required email-encryption key was not configured; that configuration issue is resolved with synthetic test properties. On 28 November 2026, `Set-Location backend; .\mvnw.cmd '-Dtest=EmailSecurityPropertiesTest,EmailEncryptionServiceTest,EmailHmacServiceTest,BackendApplicationTests' test` passed 22 tests, and `Set-Location backend; .\mvnw.cmd clean verify` passed 148 tests (0 failures/errors/skips). Test-created Spring contexts use isolated synthetic environments. The application-context run connected to local `medichannel_dev`, validated all 5 migrations, and reported the schema up to date; no migration ran. The bootstrap was disabled and did not execute. These results do not verify concurrent login behavior or assignment healthcare workflows.
- On 28 November 2026, `Set-Location backend; .\mvnw.cmd clean '-Dtest=EmailEncryptionServiceTest,EmailHmacServiceTest,JwtServiceTest,AuthenticationServiceTest' test` passed 54 tests (0 failures/errors/skips), including 11 encryption tests. The tests use synthetic key material and do not access PostgreSQL or verify database-backed persistence.
- On 28 November 2026, `Set-Location backend; .\mvnw.cmd '-Dtest=UserCreationServiceTest,EmailEncryptionServiceTest,EmailHmacServiceTest,AuthenticationServiceTest,JwtServiceTest,JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,PasswordEncoderConfigTest' test` passed 93 tests (0 failures/errors/skips), including 11 user-creation tests. The repository is mocked; no database write or persistence integration was performed.
- V4 and V5 were verified applied on local `medichannel_dev` by the read-only catalog checks noted above. No PostgreSQL concurrency or application-persistence test was performed.
- On 28 November 2026, `Set-Location backend; .\mvnw.cmd clean '-Dtest=JwtServiceTest,JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,AuthenticationServiceTest,RevokedTokenServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest' test` passed 76 tests (0 failures/errors/skips). The MVC test slice started; no PostgreSQL persistence/concurrency test occurred.
- Three frontend Vitest files contain 68 focused mocked tests for the BFF, auth routes, and CRUD forwarding. No browser-flow suite or live-backend frontend test was found.
- CI configuration is evidence of intended checks, not evidence that those checks passed in a recent run.

See [requirements traceability](./requirements-traceability.md), [architecture](./architecture.md), [technical debt](./technical-debt.md), and the [implementation roadmap](./implementation-roadmap.md) for requirement details and next work.
