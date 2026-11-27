# MediChannel Project Progress

**Last updated:** 28 November 2026
**Current branch:** `dev`
**Assignment authority:** The user-selected populated Markdown specification; the Section 15 choice over DEP-002 and the DOCX is recorded in [decision-log.md](./decision-log.md).

## Current status

| Work area | Status | Verified state |
|---|---|---|
| Health/CRUD foundation | PARTIALLY COMPLETED | Backend source contains health and CRUD-test routes; the source audit did not execute its test. |
| MediChannel domain workflows | NOT STARTED | Schema and UI route shells exist, but no assignment healthcare workflow is implemented. |
| Authentication, authorization, privacy, and encryption | PARTIALLY COMPLETED | BCrypt `PasswordEncoder`, RS256 `JwtService`, `User` mapping/repository, email HMAC-SHA256 helper, and a unit-tested credential-verification service are present. No login controller, JWT issuance from login, role mapping/authorization, registration, lockout, privacy enforcement, NIC HMAC, or AES-256-GCM field encryption exists; do not expose protected workflows. |
| Authentication/security contract | PARTIALLY COMPLETED | Architecture approved with conditions and recorded in [authentication-security-contract.md](./authentication-security-contract.md); a backend credential-verification foundation is implemented, but full authentication and mandatory conditions remain incomplete. |
| Sessions, booking, payments, medical records, and realtime | NOT STARTED | No implemented domain services/APIs or STOMP flows were found. |
| Database schema/source reconciliation | COMPLETED | The user-supplied schema-only dump was structurally compared with V1/V2 and `database/schema.sql` and matches. A separate approved V3 role-check migration file is now created but not applied; this is not evidence of a database update. |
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

## Pending and blocked work

- **BLOCKED:** Before any role mapping or migration, confirm that supplied account-row and Flyway-history evidence applies to the exact target and is sufficiently current. User-reported local outputs do not establish other environments; no mapping or migration is approved.
- **BLOCKED:** Resolve identity/token, role mapping, schema, and deployment decisions before dependent implementation.
- **IN PROGRESS:** Complete authentication only after resolving canonical role/JWT claim handling and approved lockout persistence; then implement authorization, ownership, encryption, domain APIs, booking rules, STOMP, and connected role workflows.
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
