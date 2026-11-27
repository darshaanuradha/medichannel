# MediChannel Project Progress

**Last updated:** 28 November 2026
**Current branch:** `dev`
**Assignment authority:** The user-selected populated Markdown specification; the Section 15 choice over DEP-002 and the DOCX is recorded in [decision-log.md](./decision-log.md).

## Current status

| Work area | Status | Verified state |
|---|---|---|
| Health/CRUD foundation | PARTIALLY COMPLETED | Backend source contains health and CRUD-test routes; the source audit did not execute its test. |
| MediChannel domain workflows | NOT STARTED | Schema and UI route shells exist, but no assignment healthcare workflow is implemented. |
| Authentication, authorization, privacy, and encryption | PARTIALLY COMPLETED | Login, random JWT `jti`, revocation-aware filtering, current-token logout, route authorization, and five-failure/15-minute lockout have focused test coverage. Registration, domain ownership/privacy enforcement, NIC HMAC, and AES-256-GCM remain incomplete. V4/V5 are created but not applied; database persistence is not verified. |
| Authentication/security contract | PARTIALLY COMPLETED | The conditional approval is recorded in [authentication-security-contract.md](./authentication-security-contract.md). Login/logout foundations are implemented; bootstrap, cookie/CSRF flow, WebSocket hand-off, and database migration/integration verification remain outstanding. |
| Sessions, booking, payments, medical records, and realtime | NOT STARTED | No implemented domain services/APIs or STOMP flows were found. |
| Database schema/source reconciliation | COMPLETED | The user-supplied schema-only dump was structurally compared with V1/V2 and `database/schema.sql` and matches. V3, V4, and V5 migration files are created but not applied; none is evidence of a database update. |
| Current database rows and other environments | BLOCKED | The schema-only dump has no table rows. Data in other tables, current state, and other environments are not established by the supplied evidence. |
| Assignment test/delivery evidence | NOT STARTED | No 30-case test report or assignment delivery artifacts were found in the repository. |
| Documentation audit and synchronization | COMPLETED | Maintained documentation was updated from repository evidence; no application, SQL, CI/CD, hosting, or infrastructure files were changed. |

These are project progress statuses, not claims that assignment requirements are complete. Detailed requirement-by-requirement statuses are in [requirements-traceability.md](./requirements-traceability.md).

## Completed documentation work

- Read-only inspection of backend, frontend, schema/migrations, tests, Maven/npm configuration, CI/deployment configuration, Git state, and maintained Markdown inventory.
- Corrected assignment authority references to the user-selected populated Markdown specification and recorded the user's Section 15 choice over DEP-002 and the DOCX.
- Synchronized current state, architecture, roadmap, technical debt, requirement statuses, database verification context, root/frontend READMEs, and Copilot instructions.
- Reconciled the user-supplied schema-only dump against V1/V2 and `database/schema.sql`; the comparison is structural evidence, not proof of runtime behavior or table data.
- Created this progress log and a decision log; preserved the original assignment files and protected workflow.
- Removed unsupported live-feature/deployment claims and sensitive team/infrastructure details from the root README without changing runtime configuration.
- Noted the tracked `backend/flyway-error.txt` filename; its contents were not inspected because it may contain stack traces or connection details.

## Authentication/security contract approval — 27 November 2026

- **Status:** PARTIALLY COMPLETED; the user approved the architecture with conditions. This records a design decision only, not implementation.
- Updated [authentication-security-contract.md](./authentication-security-contract.md) to distinguish approved decisions, mandatory conditions, and unresolved implementation details.
- Recorded the approval and conditions in [decision-log.md](./decision-log.md); updated the roadmap approval gate. Authentication implementation remains NOT STARTED.
- **Conditions:** inspect actual database records and Flyway migration history before any role mapping/migration; use secure one-time server-side first-ADMIN bootstrap with no hardcoded/default password; keep cookie-authenticated WebSocket handshake provisional until assignment wording and routing compatibility are verified.
- No application source, tests, SQL/migrations, manifests, environment files, CI/CD, hosting, or infrastructure were changed. No database access, application startup, or migration was performed.
- No application tests were run; this was documentation-only work.

## Database evidence and business-rule decisions — 28 November 2026

- **Evidence provenance:** the user supplied a PostgreSQL schema-only dump and prior local query outputs. The outputs report successful V1/V2 history and zero users at the time queried. Copilot inspected the dump as a file and compared it with source SQL, but did not connect to PostgreSQL or execute SQL.
- The dump structurally matches the V1/V2 application-table definitions, as documented in [database-verification-report.md](./database-verification-report.md). The schema-only dump contains no application rows and cannot establish current rows in other tables or data in other environments.
- A schema object alone does not establish runtime behavior. Domain workflows and authentication remain NOT STARTED.
- Recorded for future design only: PHYSICAL sessions require a physical room; ONLINE sessions may have `room_id` NULL. BR-04 active statuses are BOOKED, ARRIVED, IN_CONSULTATION; COMPLETED, CANCELLED, NO_SHOW are terminal. Online flow is BOOKED -> IN_CONSULTATION -> COMPLETED; NO_SHOW and cancellation follow the assignment's applicable rules. Do not introduce CONFIRMED.
- These BR decisions authorize documentation/design only and do not themselves authorize V3 or migration execution. The later V3 role-check file creation is separately approved under DEC-006; it was not applied.

## Test and verification record

| Check | Result | Notes |
|---|---|---|
| Backend `BackendApplicationTests.contextLoads` | NOT RUN | The application-context test was not run; no backend startup occurred. Database/Flyway runtime state is unverified. |
| Backend source compilation after User mapping | PASS | `Set-Location backend; .\mvnw.cmd -DskipTests compile` completed successfully; 17 main source files compiled. |
| Focused BCrypt/JWT tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=PasswordEncoderConfigTest,JwtServiceTest' test` passed: 12 tests, 0 failures, 0 errors, 0 skipped. The selected tests use explicit unit-test configurations and do not start the full application context or access PostgreSQL. |
| Focused email HMAC, BCrypt, and JWT tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=EmailHmacServiceTest,PasswordEncoderConfigTest,JwtServiceTest' test` passed: 18 tests, 0 failures, 0 errors, 0 skipped. Tests use synthetic inputs and do not access PostgreSQL. |
| Focused authentication, email HMAC, BCrypt, and JWT tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=AuthenticationServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest,JwtServiceTest' test` passed: 24 tests, 0 failures, 0 errors, 0 skipped. Authentication tests mock the repository/security collaborators and use synthetic data; no PostgreSQL access occurred. |
| Focused lockout, authentication, HMAC, BCrypt, and JWT tests | PASS | `Set-Location backend; .\mvnw.cmd clean '-Dtest=AuthenticationServiceTest,JwtServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest' test` passed: 45 tests, 0 failures, 0 errors, 0 skipped. Includes 25 authentication-service tests; all collaborators are mocked and no PostgreSQL access occurred. |
| Focused JWT, filter, logout, authentication, and authorization tests | PASS | `Set-Location backend; .\mvnw.cmd clean '-Dtest=JwtServiceTest,JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,AuthenticationServiceTest,RevokedTokenServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest' test` passed: 76 tests, 0 failures, 0 errors, 0 skipped. The MVC test slice ran; no database connection or Flyway execution occurred. |
| Persistent-lockout PostgreSQL/concurrency verification | NOT RUN | Unit tests verify service behavior and lock/transaction annotations, but no PostgreSQL integration test or simultaneous-login test ran. |
| JWT revocation PostgreSQL integration/concurrency verification | NOT RUN | Repository behavior is mocked in unit tests; V5 was not applied and no PostgreSQL revocation lookup/write or concurrent logout test ran. |
| Frontend unit/browser tests | NOT RUN | No frontend test framework or test script was found. |
| CI backend/frontend jobs | NOT RUN | Workflow configuration was inspected only; no recent workflow result was checked. |
| Supplied schema-only dump vs migration/schema source | COMPLETED | Copilot compared the provided SQL dump file with V1/V2 and `database/schema.sql`; no database connection or SQL execution occurred. |
| Copilot direct PostgreSQL inspection | NOT RUN | Copilot did not connect or execute SQL. User terminal outputs report local V1/V2 success and zero users at query time; other table data and other environments remain unverified. |
| V3 role-check migration static inspection | PASS | Confirmed the file drops and re-adds only `users_role_check`, keeps the existing `role VARCHAR(30) NOT NULL`, and permits only the four approved uppercase values. No migration was executed. |
| Live deployment/HTTPS/WSS/API routing | NOT RUN | No endpoint was contacted. |
| Prior audit `git diff --check` | PASS | Executed after the earlier documentation synchronization; this is historical evidence, not the current proposal check. |
| Prior contract proposal `git diff --check` | PASS | Historical check before this approval update; the current update is checked separately below. |
| Current approval update `git diff --check` | PASS | Run after updating this record; no whitespace errors were reported. |
| Authentication contract source/document consistency | PASS | Reviewed the proposal against current security/CORS/schema/frontend evidence and the assignment; unresolved points remain explicitly marked. |

No failure is claimed for tests that were not run. The focused authentication tests verify service behavior only; they do not verify database persistence, HTTP integration, role authorization, lockout, or assignment acceptance. Do not treat configured CI jobs, schema presence, or generated UI as passing behavior.

## User persistence mapping foundation — 28 November 2026

- Added a JPA `User` entity and `UserRepository` mapped to the existing V2 `public.users` definition. The role remains a plain string; no legacy-to-canonical role mapping, lockout-expiry field, or controller was added in that task.
- The mapping is source-only evidence. No database connection, SQL, Flyway execution, or full application-context startup was used to verify it.
- The focused BCrypt/JWT unit tests and backend compilation are recorded in the test evidence table above. Login and complete authentication remained NOT IMPLEMENTED at that stage.

## Email HMAC lookup foundation — 28 November 2026

- Added a standalone HMAC-SHA256 helper for email lookup. It applies the approved `trim()` and `toLowerCase(Locale.ROOT)` normalization and returns lowercase hexadecimal.
- The dedicated key is read from `medichannel.security.email-hmac.key` or the approved `MEDICCHANNEL_SECURITY_EMAIL_HMAC_KEY` environment variable. No key value is recorded; missing and shorter-than-32-byte UTF-8 keys fail explicitly.
- The helper is used by the credential-verification service for repository lookup. Registration, NIC HMAC, AES-256-GCM field encryption, and authorization remain NOT IMPLEMENTED. No database or Flyway access occurred.

## Canonical role-check migration — 28 November 2026

- Created `backend/src/main/resources/db/migration/V3__enforce_canonical_user_roles.sql` under explicit user approval. It replaces only `users_role_check` with a case-sensitive check permitting `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`; `role VARCHAR(30) NOT NULL` is unchanged.
- **Created, not applied.** No Flyway command, database connection, SQL execution, or data change occurred. Do not claim the database has been updated.
- Applying V3 will fail if existing rows contain legacy lowercase or other disallowed values. The user-reported zero-row output is historical and does not establish current or other-environment data. Inspect the exact target's rows and migration history and plan application compatibility/recovery before any separately authorized execution. No automatic role mapping is approved.

## Login credential-verification foundation — 28 November 2026

- Added a validated login request DTO and an authentication service that HMACs the supplied email, looks up the user, checks the BCrypt password and active/locked state, and uses the same generic invalid-credentials error for rejected accounts.
- The service returns only the user ID. It does not issue JWTs, map legacy roles, change login counters, or implement the five-failure/15-minute lockout.
- Focused tests mock the repository and security collaborators; results are recorded in the test evidence table. No controller, frontend integration, database access, or Flyway execution occurred.

## Persistent login lockout — 28 November 2026

- Implemented the approved five-failure/15-minute lockout in `AuthenticationService`: failed attempts increment once; reaching five sets `locked` and `locked_until`; a lock is active until its exact expiry; expired locks reset before password verification; successful authentication clears lockout state. Unknown users use the dummy BCrypt check without a user write, inactive users do not increment, and legacy `locked=true` rows with no expiry remain locked.
- `UserRepository` adds a pessimistic-write lookup by email HMAC, used within the service's write transaction. `User.lockedUntil` maps nullable `locked_until` as `OffsetDateTime`; failed-credential exceptions are configured not to roll back the attempt update.
- Created `backend/src/main/resources/db/migration/V4__add_user_locked_until.sql`, which adds only `public.users.locked_until TIMESTAMPTZ NULL`. **V4 is CREATED, NOT APPLIED.** No database, SQL, or Flyway operation was performed. The supplied schema evidence reports no such column, so application/JPA compatibility remains unverified until separately authorized migration and target verification.
- Focused test command and 45-pass result are recorded above. Tests use synthetic inputs and mocked persistence; no true concurrent PostgreSQL behavior was tested. The lockout implementation is not production-ready until V4 is separately applied and verified.

## JWT logout and token revocation — 28 November 2026

- Every newly issued RS256 token now has a cryptographically random `jti`; token validation rejects missing, blank, or overlength IDs while retaining issuer, audience, subject, role, issued-at, and expiry validation.
- The JWT filter preserves the existing `Long` principal and stores only validated `jti`/expiry metadata in authentication details. It checks revocation on every accepted Bearer request before setting the security context; a revoked token receives 401 and a revocation-store data-access failure fails closed with a generic 503.
- `POST /api/v1/auth/logout` requires authentication, obtains the current token's `jti` and expiry from filter-validated details, and returns 204 after revoking that token. Replays are denied by the filter after revocation; the repository uses an idempotent `ON CONFLICT DO NOTHING` insert for duplicate revocation attempts.
- Created `backend/src/main/resources/db/migration/V5__create_revoked_tokens.sql` for `public.revoked_tokens(jti, revoked_at, expires_at)` and an `expires_at` index for future cleanup. **V5 is CREATED, NOT APPLIED.** No database connection, SQL, or Flyway execution occurred. No raw JWT is persisted.
- The focused suite passed 76 tests as recorded above. There was no PostgreSQL integration/concurrency test, so transaction behavior, the native insert, lookup availability, and schema compatibility remain unverified. Logout/revocation is not production-ready until V4 and V5 are applied and PostgreSQL integration is verified.
- No cleanup scheduler was added. A later reviewed maintenance task can remove records with `expires_at <= CURRENT_TIMESTAMP`; expired JWTs remain invalid because JWT expiry is checked before revocation lookup.

## Pending and blocked work

- **BLOCKED:** Before applying V3, V4, or V5, inspect user rows and Flyway history for the exact target and confirm current migration state. User-reported local outputs do not establish other environments. No migration execution is approved by creating these files.
- **BLOCKED:** Resolve remaining bootstrap, cookie/CSRF, WebSocket hand-off, and deployment decisions before their dependent implementation.
- **IN PROGRESS:** Complete authentication hardening and database verification; then implement domain ownership/privacy, encryption, booking rules, STOMP, and connected role workflows.
- **NOT STARTED:** Create and execute the assignment's 30+ test cases and required external delivery materials.

See the [roadmap](./implementation-roadmap.md) for dependencies and the [technical-debt register](./technical-debt.md) for risks.

## Modified files

Documentation modified or created by the audit:

- `.github/copilot-instructions.md`
- `README.md`
- `docs/engineering/architecture.md`
- `docs/engineering/current-state.md`
- `docs/engineering/implementation-roadmap.md`
- `docs/engineering/technical-debt.md`
- `docs/engineering/requirements-traceability.md`
- `docs/engineering/database-verification-report.md`
- `docs/engineering/decision-log.md` (created)
- `docs/engineering/progress.md` (created)
- `frontend/README.md`

The worktree already contained an edited `.github/copilot-instructions.md` and an untracked `database-verification-report.md` from earlier user-authorized work; both were preserved and integrated. No changes were made to application source, tests, SQL/migrations, package manifests, environment files, assignment sources, generated `frontend/AGENTS.md`, CI workflows, hosting, or infrastructure. Nothing was committed or pushed.

### Files changed for the authentication/security contract proposal

- `docs/engineering/authentication-security-contract.md` — created as a proposed contract.
- `docs/engineering/progress.md` — recorded proposal status and verification boundaries.
- `docs/engineering/decision-log.md` — added DEC-004 as proposed and not approved.
- `docs/engineering/implementation-roadmap.md` — marked contract approval IN PROGRESS; implementation remains NOT STARTED.

### Files changed to record conditional approval

- `docs/engineering/authentication-security-contract.md` — records APPROVED WITH CONDITIONS, approved decisions, mandatory conditions, and unresolved details.
- `docs/engineering/progress.md` — records conditional approval; authentication implementation remains NOT STARTED.
- `docs/engineering/decision-log.md` — updates DEC-004 to APPROVED WITH CONDITIONS.
- `docs/engineering/implementation-roadmap.md` — marks contract approval PARTIALLY COMPLETED; implementation remains NOT STARTED.

## Next prerequisite (not started)

Before any role mapping or migration, use evidence for the exact target database covering actual account rows and Flyway history. The user-supplied local outputs report V1/V2 success and zero users at query time, but Copilot did not independently inspect PostgreSQL and this evidence does not authorize a mapping or migration. Separate implementation/migration authorization remains required.
