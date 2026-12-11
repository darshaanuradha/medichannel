# MediChannel Decision Log

Record significant project decisions with their reason and effect. Each entry states its authorization scope; no entry authorizes migration execution or deployment unless explicitly stated.

## DEC-001 — Use populated Markdown specification and Section 15 deployment target

- **Date:** 27 November 2026
- **Decision maker:** User
- **Decision:** Treat `docs/assignment/assignment-specification.md` as the assignment authority for this audit and use its Section 15 deployment target.
- **Reason:** The Markdown specification is populated. After two deployment conflicts were identified, the user explicitly selected Section 15 over both the Markdown's DEP-002 row and the DOCX.
- **Known conflicts:** Section 15 specifies free services: PostgreSQL on Neon/Supabase, Spring API/WebSockets on three AWS EC2 servers, and frontend on Vercel. DEP-002 in the same Markdown file and the original DOCX instead name Render/Railway for the API.
- **Impact:** Engineering status, deployment target references, traceability, roadmap, and README use Section 15, not DEP-002. The DOCX and assignment Markdown remain unchanged.
- **Implementation effect:** Documentation only. No source, database, CI/CD, hosting, or deployment change is authorized by this decision.

## DEC-002 — Preserve existing CI/CD and hosting configuration

- **Date:** 27 November 2026
- **Decision maker:** User instruction
- **Decision:** Treat the existing workflow, automatic deployment, hosting, infrastructure, and branch merge process as protected. Any deployment-related proposal requires prior explanation of necessity, impact, risks, and rollback, plus explicit approval.
- **Evidence:** `.github/workflows/ci.yml` triggers on pushes and pull requests for `develop` and `main`; deployment is gated to successful jobs on a push to `main`. The current checkout/README use `dev`.
- **Impact:** The branch naming discrepancy is documented only. No CI/CD, hosting, branch, environment, or infrastructure settings were changed.

## DEC-003 — Do not assert live database or deployment state without verification

- **Date:** 27 November 2026
- **Decision maker:** Audit evidence rule
- **Decision:** Distinguish repository/source inspection, user-performed read-only database outputs, user-supplied database artifacts, and direct Copilot database inspection. Never claim direct Copilot inspection unless it occurred. Treat workflow configuration as configuration evidence, not proof of a successful or live deployment.
- **Evidence update — 28 November 2026:** The user supplied local PostgreSQL query outputs reporting successful V1/V2 history and zero users at query time, and a schema-only dump. Copilot inspected the dump as a file and compared it with V1/V2; the database verification report records a structural match. Copilot did not connect to PostgreSQL or execute SQL. The dump contains no table rows and does not establish current data in other tables or any other environment.
- **Later evidence update — 28 November 2026:** A subsequent authorized local verification used read-only PostgreSQL catalog queries and `BackendApplicationTests` with synthetic properties. Local `medichannel_dev` was at V1-V5, JPA validation succeeded, and Flyway reported the schema up to date; no migration ran. The users table had zero rows at that query time. Synthetic database-backed CUSTOMER registration/login, `/me`, logout, and revoked-token rejection were also exercised locally. These results do not verify other environments, current records after that inspection, booking/privacy workflows, or live deployment. The earlier origin/capture time of the supplied schema-only dump remains unverified.
- **Reason:** An earlier Copilot-led catalog session was not established; later user-performed read-only evidence and the supplied dump must retain their distinct provenance.
- **Impact:** Documentation distinguishes the earlier user-supplied dump/terminal evidence from later direct, read-only local verification. Neither is evidence for other environments or untested assignment behavior.

## DEC-004 — Approve authentication and security architecture with conditions

- **Date:** 27 November 2026
- **Decision maker:** User.
- **Status:** APPROVED WITH CONDITIONS.
- **Approval:** The user approved canonical roles `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER` with unauthenticated Guest; Spring Boot JWT issuance/validation; 15-minute JWT lifetime; RS256; no refresh token initially; `__Host-medichannel_session` and its proposed HttpOnly/Secure/SameSite=Lax/Path=/, no-Domain flags; CSRF and Origin checks; five-failure/15-minute lockout; server-side logout revocation; strict backend ownership and clinical-data authorization; and a **provisional** cookie-authenticated WebSocket handshake.
- **Mandatory conditions:** (1) Do not map or migrate existing database role values until actual database records and Flyway migration history have both been inspected. (2) First ADMIN creation must use a secure, one-time server-side bootstrap; never use a hardcoded/default administrator password. (3) Cookie-authenticated WebSocket handshake remains provisional until assignment wording and existing deployment/routing compatibility are verified.
- **Reason:** Record the user's security architecture approval while retaining safeguards for unknown database contents, bootstrap secrets, and WebSocket routing.
- **Known unresolved matters:** Exact issuer/audience identifiers, claim serialization, key custody/rotation values, bootstrap inputs and trigger, CSRF token mechanism and trusted origin, lockout concurrency/reset semantics, revocation persistence, customer password recovery, actual role mapping, and WebSocket routing/assignment interpretation.
- **Effect:** Architectural direction is approved with conditions; this decision alone does not authorize application/source changes, schema changes, migration execution, database access, environment changes, CI/CD, hosting, infrastructure, or deployment work. DEC-006 separately authorizes creation of the canonical role-check migration only.
- **Next gate:** Resolve the conditions and implementation details, then obtain a separate implementation-task authorization. Do not begin implementation under this decision-log update.

## DEC-005 — Record BR-01/04/08 semantics for future design

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** APPROVED FOR DOCUMENTATION/DESIGN ONLY.
- **Decision:** For future schema design, PHYSICAL sessions require a physical room and ONLINE sessions may have `room_id` NULL. BR-04 active appointment statuses are `BOOKED`, `ARRIVED`, and `IN_CONSULTATION`; `COMPLETED`, `CANCELLED`, and `NO_SHOW` are terminal. The online lifecycle is `BOOKED` → `IN_CONSULTATION` → `COMPLETED`; an unattended appointment may become `NO_SHOW` under applicable session rules, and cancellation follows BR-07. Do not introduce `CONFIRMED`.
- **Reason:** Record the user's approved interpretation of the assignment wording without changing the assignment source or treating current schema values as compliant.
- **Effect:** Documentation/design semantics only. The existing schema, application, and migration history were unchanged by this decision. It does not itself approve V3 or migration execution; DEC-006 separately approves creation of the role-check migration only.

## DEC-006 — Approve creation of canonical user-role constraint migration

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** APPROVED FOR MIGRATION CREATION ONLY; NOT APPLIED.
- **Decision:** Create V3 replacing only `users_role_check` so `users.role` allows exactly `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`. Keep `VARCHAR(30) NOT NULL`; do not rename columns, alter other constraints, or convert legacy role values.
- **Reason:** Enforce the approved canonical role vocabulary at the schema constraint.
- **Data impact and compatibility:** Creating the SQL file changes no data. Applying it will fail if existing values do not satisfy the new check. The user-reported zero-row result applies only to one historical local query; the target's current data and other environments are not verified. Do not infer mappings, and verify application writers are compatible before execution.
- **Rollout and recovery:** Do not execute V3 without separate authorization and target-specific row/history inspection. PostgreSQL/Flyway transactional DDL is expected to roll back a failed constraint validation; verify on a disposable database before any real run. After successful application, restoring the legacy constraint may fail if canonical values exist; plan recovery through a reviewed forward migration/data plan.
- **Effect:** V3 was created at `backend/src/main/resources/db/migration/V3__enforce_canonical_user_roles.sql` and was not applied by this task. No database update is claimed. This approval does not authorize role mapping, database access, or migration execution.

## DEC-007 — Approve JWT ID revocation and logout

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** APPROVED FOR IMPLEMENTATION AND V5 CREATION; NOT APPLIED.
- **Decision:** Issue each access token with a cryptographically random unique `jti`; persist revoked IDs only (never raw JWTs) with `revoked_at` and `expires_at`; check revocation on every authenticated request; have logout revoke only the current validated token. Keep the existing `Long` user-ID principal, carrying validated `jti` and expiry separately in authentication details.
- **Migration:** Create V5 for `public.revoked_tokens(jti VARCHAR(128) PRIMARY KEY, revoked_at TIMESTAMPTZ NOT NULL, expires_at TIMESTAMPTZ NOT NULL)`. An `expires_at` index is included to support later cleanup. **V5 is created but not applied.** No database access, SQL execution, or Flyway run is authorized by this decision.
- **Duplicate requests and cleanup:** Revocation inserts are idempotent on `jti`. No cleanup scheduler is included. A later reviewed maintenance task may delete records after expiry; expired JWTs remain invalid because JWT expiry is checked before revocation lookup.
- **Verification boundary:** Focused unit/MVC tests may use synthetic keys and mocked repositories. The feature is not production-ready until V4 and V5 are separately applied and PostgreSQL persistence, availability/fail-closed behavior, and relevant concurrency are verified.
- **Effect:** Do not store raw JWTs or change role mapping, lockout behavior, frontend, CI/CD, deployment, or infrastructure. Do not execute V4/V5 or access a database under this approval.

## DEC-008 — Approve AES-256-GCM email encryption foundation

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** APPROVED DESIGN; STANDALONE FOUNDATION IMPLEMENTED AND TESTED.
- **Decision:** Use Java JCA `AES/GCM/NoPadding`, exactly 32 bytes of Base64-decoded key material from `medichannel.security.email-encryption.key` / `MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY`, a fresh cryptographically random 12-byte nonce per encryption, and a 128-bit authentication tag. Store as `v1:<base64-nonce>:<base64-ciphertext-and-tag>` and authenticate the `v1:` header as additional authenticated data.
- **Verification:** On 28 November 2026, `Set-Location backend; .\mvnw.cmd clean '-Dtest=EmailEncryptionServiceTest,EmailHmacServiceTest,JwtServiceTest,AuthenticationServiceTest' test` passed 54 tests with zero failures, errors, or skips. Encryption tests use synthetic key material.
- **Effect and boundary:** At the time this decision was recorded, the service and configuration did not integrate with `User` or repositories. DEC-009 records the later user-authorized creation-service integration. No database connection or verification of persisted records is claimed.

## DEC-009 — Approve transactional encrypted user creation foundation

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** IMPLEMENTED AND FOCUSED-TESTED.
- **Decision:** Add a reusable transactional user-creation service that accepts plaintext email transiently, normalizes with the existing `trim()` and `toLowerCase(Locale.ROOT)` rule, encrypts that normalized value, computes its HMAC, BCrypt-hashes the password, and persists only ciphertext/HMAC/password hash plus the caller-supplied unchanged role value.
- **Duplicate/privacy handling:** Reject an existing HMAC lookup before writing and translate a concurrent unique-key conflict to a safe duplicate-email error. Mark email ciphertext, email HMAC, and password hash getters ignored for JSON serialization.
- **Verification:** On 28 November 2026, `Set-Location backend; .\mvnw.cmd '-Dtest=UserCreationServiceTest,EmailEncryptionServiceTest,EmailHmacServiceTest,AuthenticationServiceTest,JwtServiceTest,JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,PasswordEncoderConfigTest' test` passed 93 tests with zero failures, errors, or skips. Tests use synthetic inputs and a mocked user repository; no database write occurred.
- **Effect and boundary:** Source inspection found no prior user-creation call path, so this service establishes the reusable path. No endpoint, registration flow, ADMIN bootstrap, role mapping, schema, migration, database, or login behavior was changed. Do not claim existing accounts or live database values are encrypted; integration with an account-creation flow and database-backed verification remain outstanding.

## DEC-010 — Approve secure one-time first-ADMIN bootstrap implementation

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** IMPLEMENTED AND FOCUSED-TESTED; NOT RUN AGAINST A DATABASE.
- **Decision:** Bootstrap is disabled unless `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED=true` is present in the server process environment. Read the initial email and password only from `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL` and `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD`; do not provide defaults or a request endpoint.
- **Creation and idempotency:** Validate configuration without exposing values, acquire a transaction-scoped PostgreSQL advisory lock, and check whether any ADMIN exists. If none exists, call `UserCreationService` with fixed role `ADMIN`; otherwise skip. This uses the existing email normalization, AES-256-GCM, HMAC, password policy, and BCrypt path. Public registration remains fixed to `CUSTOMER`.
- **Safe procedure:** Inject the three values through protected server environment configuration for the intended startup only. After provisioning, disable the flag and remove the credential variables. Do not store them in source, application properties, command-line arguments, request data, logs, or documentation.
- **Verification:** `Set-Location backend; .\mvnw.cmd '-Dtest=AdminBootstrapRunnerTest,AdminBootstrapServiceTest,UserCreationServiceTest,SecurityConfigAuthorizationTest' test` passed 56 tests (0 failures/errors/skips). Tests use synthetic credentials and mocked persistence; no full backend startup, bootstrap execution, DB write, Flyway run, or migration occurred.
- **Boundary:** No schema/migration, login/JWT, encryption algorithm, CI/CD, deployment, hosting, infrastructure, or merge workflow change. Local V1–V5 schema/history were previously verified read-only; the bootstrap has not been executed and production/other environments are unverified.

## DEC-011 — Preserve Secure production cookies and enable plain-HTTP local development

- **Date:** 28 November 2026
- **Decision maker:** Implementation of the approved authentication architecture under the explicit local-integration authorization.
- **Decision:** Continue using `__Host-medichannel_session`, `__Host-medichannel_csrf`, HTTP-only session cookies, non-HTTP-only CSRF cookies, and Secure cookies in production. In `NODE_ENV=development`, use `medichannel_session` and `medichannel_csrf` cookie names with non-Secure flags so the Next.js BFF can be exercised over plain local HTTP.
- **Reason:** Plain-HTTP localhost cannot set or exercise the `__Host-` Secure-cookie variant. The environment gate does not alter production cookie properties.
- **Verification:** The local Next.js BFF passed synthetic registration, login, `/me`, logout, and revoked-token checks over HTTP on 28 November 2026.
- **Boundary:** This decision does not authorize weakening production TLS, HTTPS, WSS, or deployment configuration. Browser HTTPS remains required for production.

## DEC-012 — Approve gated temporary HTTP university demonstration

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** APPROVED FOR SOURCE, TEST, AND RELATED DOCUMENTATION CHANGES; NOT DEPLOYED.
- **Decision:** For the temporary university demonstration only, allow the frontend at `http://18.140.113.216` to use the exact backend URL `http://172.31.10.5:8080/api/v1` when and only when `MEDICHANNEL_DEMO_HTTP=true` and `AUTH_COOKIE_SECURE=false` are both explicitly configured. The backend URL is read from server-only runtime `MEDICHANNEL_BACKEND_URL`. Production otherwise defaults to Secure cookies and rejects HTTP backend URLs.
- **Cookie behavior:** Secure mode uses the `__Host-` cookie names; the explicitly gated HTTP demo uses the non-prefixed names. Session `HttpOnly`, CSRF double-submit/Origin validation, JWT validation, expiry limits, authorization, and session revocation remain unchanged.
- **Reason and risk:** The temporary university demo endpoint is HTTP-only. HTTP does not protect credentials or session tokens in transit, so this exception is for synthetic demonstration accounts/data only. Restore HTTPS and Secure cookies before any real user or patient data is handled; the assignment's HTTPS requirement remains the final target.
- **Effect:** Source, focused tests, and related documentation only. This decision does not authorize CI/CD, Nginx, systemd, AWS, backend, database, migration, `/ws`, deployment, commit, or push changes. Production runtime configuration and routing remain unverified.

## DEC-013 — Validate production request origins against explicit configuration

- **Date:** 28 November 2026
- **Decision maker:** User.
- **Status:** IMPLEMENTED IN SOURCE AND TESTED; NOT DEPLOYED.
- **Decision:** In production, require server-only `MEDICHANNEL_PUBLIC_ORIGIN`, validate it as a canonical origin, and compare the request's `Origin` header exactly against it. Permit HTTP only when both `MEDICHANNEL_DEMO_HTTP=true` and `AUTH_COOKIE_SECURE=false`; otherwise require HTTPS. Do not derive the expected origin from request URL, Host, or forwarded headers.
- **Reason:** Reverse-proxy request URLs may not reflect the browser-visible origin. A fixed, explicitly configured public origin avoids trusting proxy or attacker-supplied headers while allowing the approved HTTP demonstration.
- **Security boundary:** Missing, malformed, `null`, or mismatched Origin values are rejected. The existing CSRF cookie/header double-submit and timing-safe comparison remain mandatory.
- **Effect:** BFF source, mocked tests, and related documentation only. No Nginx, systemd, AWS, backend, database, migration, CI/CD, workflow, deployment, commit, or push change is authorized or performed. Runtime configuration remains unverified.

## DEC-014 — Use V6 account status as the JPA account-state authority

- **Date:** 30 November 2026
- **Decision maker:** User, through Stage 2A implementation authorization.
- **Decision:** Map `users.account_status` as a Java string enum and do not map the legacy `users.active` column in `User`. Set existing user-creation flows to `ACTIVE`; reject any non-ACTIVE account during login.
- **Compatibility:** V6's database trigger synchronizes old active-only writes with `account_status` and new status writes with `active`. Application code must not maintain a second writable Java status field. V6 remains untracked Stage 1 work, and its application state is not established by this task.
- **Verification:** Focused CUSTOMER creation, ADMIN bootstrap, login, pending/deactivated rejection, lockout, and registration tests passed on 30 November 2026. No database or migration was accessed.
- **Boundary:** This decision covers only the account-status foundation. It does not authorize staff creation, activation codes, JWT-filter changes, a new migration, frontend/BFF work, or database/migration execution.

## DEC-015 — Establish independent versioned staff cryptographic services

- **Date:** 30 November 2026
- **Decision maker:** User, through Stage 2B implementation authorization.
- **Status:** IMPLEMENTED AND FOCUSED-TESTED; STANDALONE ONLY.
- **Decision:** Use a dedicated versioned HMAC-SHA-256 key ring for activation-code digests, a separate versioned AES-256-GCM key ring for staff display names, and a third separate versioned HMAC-SHA-256 key ring for rate-limit scope digests. Each active version is explicit, each key is standard Base64 encoding of exactly 32 random bytes, and prior versions remain available by version for controlled rotation. Purpose-specific domain separation is required for activation and rate-limit HMACs. Activation digest verification uses `MessageDigest.isEqual`. Startup rejects duplicate key material across these key rings and existing email encryption/HMAC keys.
- **Display-name contract:** Store/display-name ciphertext as `vN:<base64-12-byte-nonce>:<base64-ciphertext-and-128-bit-tag>`. Bind AES-GCM additional authenticated data to the `users` record ID, `display_name` field, and key version. Use a fresh `SecureRandom` nonce for each encryption and fail safely on malformed, unsupported, wrong-record, or tampered ciphertext.
- **Configuration:** Spring requires separate active-version and key-ring configuration for all three purposes. `run-local.ps1` reads versioned files under the developer's local secrets directory, validates key sizes and active versions, and never prints values. No key material was generated or added to the repository. No existing email crypto service or key was changed/reused as a fallback.
- **Verification:** `Set-Location backend; .\mvnw.cmd '-Dtest=ActivationCodeHmacServiceTest,RateLimitScopeHmacServiceTest,StaffDisplayNameEncryptionServiceTest,StaffCryptographyPropertiesTest' test` passed 16 tests (0 failures/errors/skips); `backend/run-local.ps1` passed a PowerShell parser check. No database, service, production system, migration, or full Maven suite was accessed/run.
- **Boundary:** Standalone crypto/configuration foundation only. It does not implement staff account creation, activation persistence/lifecycle, PostgreSQL rate limiting, audit events, JWT filter changes, controllers, BFF/frontend, migrations, deployment, or infrastructure. Further stages require their own authorized scope.

## DEC-016 — Implement Stage 2C staff provisioning with ADMIN-visible normalized email

- **Date:** 30 November 2026
- **Decision maker:** User, through Stage 2C implementation authorization and the clarification response.
- **Status:** IMPLEMENTED AND FOCUSED-TESTED FOR STAGE 2C.
- **Decision:** Implement ADMIN-only creation of DOCTOR/MANAGER accounts and ADMIN-only paginated listing. Return normalized plaintext email only in the authenticated ADMIN response, as selected by the user after source inspection found no pre-existing email response representation. Keep passwords/hashes, activation HMAC/digest, key version, issuer identifiers, and internal security details out of API responses.
- **Creation integrity:** Flush the identity-generated user row to obtain its actual ID before encrypting/persisting display name. Persist the activation HMAC/key version, then write the V2 audit event in the same service transaction. Leave V2 `audit_logs.ip_address` null because no trusted request-IP source was established.
- **Operational boundary:** No V1–V6 change, activation/consumption/reissue flow, rate-limiter operation, frontend/BFF, database access, application startup, or deployment work is included. Do not use for real operational provisioning before PostgreSQL rate limiting and the remaining security stages. V6 application state remains unverified.
- **Verification:** `Set-Location backend; .\mvnw.cmd clean '-Dtest=AdminStaffAccountServiceTest,AdminStaffAccountControllerTest,SecurityConfigAuthorizationTest,UserCreationServiceTest,AuthenticationServiceTest' test` passed 108 tests (0 failures/errors/skips), including 24 Stage 2C tests. Persistence is mocked and MVC uses test contexts; no database was accessed.

## DEC-017 — Harden duplicate-email classification and staff response caching

- **Date:** 30 November 2026
- **Decision maker:** User, through Stage 2C.1 implementation authorization.
- **Status:** IMPLEMENTED AND FOCUSED-TESTED.
- **Duplicate constraint:** PostgreSQL derives `users_email_hmac_key` from `email_hmac VARCHAR(128) NOT NULL UNIQUE` in V2. Exception handling now accepts only that constraint name or matching constraint text for SQL-state 23505. Other unique constraints remain `DataIntegrityViolationException` or `UserCreationException`, and activation-code constraints remain separate.
- **No-store handling:** Spring Security authentication-entry-point and access-denied handlers set `Cache-Control: no-store` for staff-account paths. The JWT filter also sets the header for staff 401 and 503 branches. Existing route authorization and CSRF/Origin behavior is unchanged.
- **Boundary:** No migration was changed or executed and no database/application service was accessed. Focused controller/service tests passed 45 cases.

## DEC-018 — Implement Staff Account Activation for Stage 2D

- **Date:** 30 November 2026
- **Decision maker:** User, through Stage 2D implementation authorization.
- **Status:** IMPLEMENTED AND FOCUSED-TESTED.
- **Activation flow:** Public `POST /api/v1/auth/activate-staff` accepts normalized email, activation code, and permanent password only. It resolves the staff by email HMAC, locks the user first, requires a DOCTOR/MANAGER PENDING_ACTIVATION account, locks the outstanding activation-code row, rechecks expiry/status/HMAC under the locks, replaces the password hash, sets ACTIVE, consumes the code, and records `STAFF_ACCOUNT_ACTIVATED`.
- **Cryptography and privacy:** Existing activation HMAC verification uses the persisted key version and constant-time digest comparison. Existing password validation and configured strength-12 BCrypt are reused. Plaintext code/password are not persisted or audited.
- **Transaction and response:** One Spring transaction owns password/status/code/audit writes. Failures propagate for transaction rollback; PostgreSQL rollback/concurrency remains unverified. The endpoint returns 204 without a JWT/session/cookie and sets `no-store` on success and errors.
- **Boundary:** No migration or V7, database access, application startup, rate limiting, reissue, frontend/BFF, CI/CD, deployment, or infrastructure change was made. No real database concurrency test is claimed.
- **Verification:** `Set-Location backend; .\mvnw.cmd clean '-Dtest=StaffActivationServiceTest,StaffActivationControllerTest,AuthenticationServiceTest,SecurityConfigAuthorizationTest' test` passed 80 tests (0 failures/errors/skips).

## DEC-019 — Verify Stage 2D using a disposable PostgreSQL cluster

- **Date:** 30 November 2026
- **Decision maker:** User, through Stage 2D.1 integration-test authorization.
- **Status:** COMPLETED — TEST ENVIRONMENT ONLY.
- **Environment:** Use the installed PostgreSQL 18 server utilities to initialize a new GUID-named cluster beneath the current user's temporary directory, bind only to `127.0.0.1`, choose a free port, and create a uniquely named `medichannel_stage2d_*` database. Verify PostgreSQL version, database, host, port, data directory, and zero public tables before running Flyway or tests.
- **Isolation and cleanup:** The runner refuses to proceed unless the database URL and data directory match the unique disposable cluster. It checks that test connections are gone before stopping the instance and removes only its own temporary directory. The run did not access `medichannel_dev`, another existing database, shared services, or production.
- **Verification:** V1–V6 migration/backfill, V6 compatibility/constraints, staff activation, lock contention, three rollback injection points, and focused regression tests passed. Exact evidence is in the [Stage 2D.1 verification report](./runtime-validation-report.md).
- **Boundary:** Test-only PostgreSQL results do not establish V6 state on any existing database. No migration, production code, existing database, CI/CD, deployment, hosting, or infrastructure configuration was changed. No commit or push was made.

## DEC-020 — Implement PostgreSQL-backed staff provisioning rate limits

- **Date:** 1 December 2026
- **Decision maker:** User, through Stage 2E implementation authorization.
- **Status:** IMPLEMENTED AND VERIFIED ON A FRESH DISPOSABLE POSTGRESQL CLUSTER; NOT DEPLOYED.
- **Counters/schema:** Reuse V6 `staff_activation_rate_limits`; its existing columns/constraints support operation, key version, scope digest, fixed-window start/count/expiry, and indexed cleanup. No migration was created or modified. PostgreSQL upserts use database time, epoch-aligned fixed windows, atomic conflict updates, and saturation at limit+1.
- **Policies:** `ACTIVATION_ATTEMPT`: 10 per 15 minutes by canonicalized socket peer IP; `ADMIN_STAFF_CREATE`: 5 per hour by authenticated ADMIN ID plus HMAC of normalized target email; `ADMIN_ACTIVATION_REISSUE`: 5 per hour by authenticated ADMIN ID plus target account ID. The activation interceptor counts POST attempts before request-body parsing/Bean Validation. Forwarded-IP headers are ignored.
- **Transactions and HTTP:** Counter increments run in `REQUIRES_NEW`, commit before protected business work, and remain counted if that work rolls back. Database failures fail closed with 503; exceeded limits return 429 and database-derived `Retry-After`; relevant responses set `Cache-Control: no-store`. Reissue preserves user-first/code-second lock ordering and the single-outstanding-code rule.
- **Crypto/privacy:** Reuse the Stage 2B dedicated rate-limit HMAC key ring. Purpose is included in scope derivation; operation values and key version partition scopes; only versioned digests are persisted. No plaintext IP, email, activation code, or HMAC key is written to limiter rows/logs.
- **Cleanup:** Add a callable transaction that removes no more than 1,000 expired rows using ordered selection and `FOR UPDATE SKIP LOCKED`. No scheduler is enabled. Scheduling remains an operational decision.
- **Verification:** `& .\\backend\\scripts\\test-stage2e-postgres.ps1` passed 11 tests (0 failures/errors/skips) on a fresh PostgreSQL 18.6 cluster at `127.0.0.1:63196`, database `medichannel_stage2e_d82e39bbcf72`; it verified an empty dedicated database and unique temporary data directory before V1–V6, confirmed no remaining test connections, stopped the server, and removed the cluster. The final Stage 2D runner passed 1 migration + 8 activation PostgreSQL + 186 focused regression tests (195 total, all passed). Details are in the [Stage 2E verification report](./rate-limit-verification-report.md).
- **Security review:** The bounded review found no actionable vulnerabilities in the Stage 2E changes.
- **Operational limitations:** Proxy topology is unverified; behind a proxy, the socket peer may group clients. All instances must use the same active HMAC key version; coordinate rotations so no mixed key versions serve the same window and switch at a UTC hourly boundary. Cleanup is unscheduled. Existing, shared, and production databases and live multiple-instance behavior were not accessed or verified.
- **Boundary:** No existing database, CI/CD, deployment, hosting, AWS/EC2, Nginx, systemd, or production configuration was accessed or changed. No commit or push was created.

## DEC-021 — Enforce JWT account status and role on every request

- **Date:** 1 December 2026
- **Decision maker:** User, through Stage 2F implementation authorization.
- **Status:** IMPLEMENTED AND VERIFIED IN SOURCE, FOCUSED TESTS, AND A FRESH DISPOSABLE POSTGRESQL CLUSTER.
- **Sequence:** Preserve JWT signature/expiry/claims validation, then JTI revocation lookup, then a narrow read-only PostgreSQL lookup. Missing or malformed subject/role are rejected before database lookup. Missing user, PENDING_ACTIVATION, DEACTIVATED, invalid database role, and token/database role mismatch produce generic 401 responses. Revocation or account lookup database failures return 503. Invalid and unavailable security paths set `Cache-Control: no-store` and do not issue replacement JWTs.
- **Authority:** Use the database role for Spring authorities only after exact equality with the token role. No cache, local status snapshot, or asynchronous lookup is used.
- **Data/implementation:** Reuse V6 `users.account_status` and existing canonical role constraints. Add only a narrow repository projection; no entity change or migration is needed.
- **Verification:** The targeted filter/MVC suite passed 77 tests. The disposable PostgreSQL runner passed 1 migration, 9 integration, and 193 focused regression tests with 0 failures/errors/skips, including immediate projection of status and role updates.
- **Boundary:** No existing/local/shared/production database was accessed, no migration was modified or applied to an existing database, and no CI/CD, deployment, hosting, AWS/EC2, Nginx, systemd, commit, or push occurred.

## DEC-022 — Integrate staff operations into dedicated Next.js BFF routes

- **Date:** 1 December 2026
- **Decision maker:** User, through Stage 3B implementation authorization.
- **Status:** IMPLEMENTED AND VERIFIED WITH MOCKED FRONTEND TESTS; NO LIVE BACKEND/DATABASE/UI WORK.
- **Routes:** Use dedicated same-origin handlers for staff create/list, staff activation-code reissue, and public staff activation. Do not route these operations through or broaden the existing CRUD catch-all.
- **Security:** ADMIN routes verify an existing session through `/auth/me`, require the returned `ADMIN` role, and forward the session JWT only as a server-side Bearer header. Backend Spring authorization remains the final authority. Public activation preserves exact Origin and double-submit CSRF validation.
- **Validation and responses:** Restrict payload fields, page/size/status values, staff-ID format, and backend paths. Preserve backend 400/401/403/404/409/429/503 statuses, forward only integer `Retry-After` values from 429 responses, map network/configuration failures safely to 503, and set `Cache-Control: no-store` on every route response.
- **Sensitive data:** Return create/reissue activation codes only in the immediate authorized JSON response and do not persist, log, URL-encode, cookie, or otherwise retain them in BFF code. Activation password and code fields are forwarded only in the activation POST body.
- **Verification:** The focused staff BFF suite passed 33 tests; the full frontend Vitest suite passed 101 tests across 4 files; TypeScript and ESLint passed; `git diff --check` passed.
- **Stage 3B.1 hardening update:** Positive integer `Retry-After` values are limited to 3600 seconds and invalid values are omitted. Staff create and activation use streamed bounded byte reads, while reissue rejects unexpected nonempty bodies. Staff routes and missing CRUD catch-all response paths use `no-store`; unsupported staff methods return no-store 405 responses.
- **Stage 3B.1 verification update:** The focused staff/BFF/CRUD suites passed 112 tests; the complete frontend Vitest suite passed 120 tests across 4 files; TypeScript, ESLint, and `git diff --check` passed.
- **Stage 3B.2 verification update:** Stream overflow cancellation is independent of stream read errors, explicit HEAD handlers return no-store 405 without a body, route-level 429 headers are validated, and catch-all boundary cases are separately tested. Focused suites passed 125 tests and the complete frontend suite passed 133 tests.
- **Boundary:** No UI page/component, backend code, database, migration, CI/CD, deployment, hosting, AWS/EC2, Nginx, systemd, commit, or push change was made.

## DEC-023 — Invalidate matching creation code on confirmed reissue

- **Date:** 1 December 2026
- **Decision maker:** User, through Stage 3C.2E.1 requirements.
- **Status:** IMPLEMENTED AND VERIFIED IN SOURCE AND NODE-BASED TESTS.
- **Coordination:** Keep creation-code values local to the creation form. The parent coordinates only account IDs and reissue response state. A confirmed reissue removes the matching creation response from form state before the invalidation render commits; unrelated creation codes remain untouched.
- **Cancellation/failure:** Opening or cancelling the confirmation does not clear a code. Once Confirm starts the request, the matching old code stays cleared even on failure because the server may have invalidated it. A successful response displays the replacement, which is not removed by list refresh.
- **Session expiry:** A 401 on create, list, or reissue clears both transient code states before redirecting to login.
- **Validation:** Validate creation and list response shapes at the frontend staff feature boundary; preserve the shared API helper, contracts, BFF, and backend behavior.
- **Verification:** Focused staff tests passed 93 cases and full frontend Vitest passed 247 tests. `npx tsc --noEmit --incremental false`, `npm run lint`, and `git diff --check` passed. Tests use Node Vitest; browser interaction and live-backend behavior remain unverified.
- **Boundary:** No dependencies, shared API/contracts, BFF, backend, database, migrations, CI/CD, deployment, hosting, or infrastructure were changed; no commit or push was created.

## DEC-024 — Approve the first customer booking API contract

- **Date:** 4 December 2026
- **Decision maker:** User, through the Stage 1 API-contract clarification.
- **Status:** IMPLEMENTED IN BACKEND SOURCE; DATABASE AND FRONTEND INTEGRATION NOT VERIFIED.
- **Routes:** Public `GET /api/v1/sessions`; CUSTOMER-only `POST /api/v1/appointments`; CUSTOMER-only `GET /api/v1/appointments/me`.
- **Discovery filters:** Optional `doctorId`, `specialisationId`, `date`, and `type`; return only bookable OPEN/SCHEDULED sessions with available capacity and the physical/online cutoff still open.
- **Pagination:** Use `content`, `page`, `size`, `totalElements`, and `totalPages`, matching the existing backend page-response convention.
- **Patient identity:** Resolve the patient row from the authenticated user ID. Do not accept a patient ID from the request. If no profile row exists, return a conflict; customer profile creation remains outside this stage.
- **Boundary:** This decision authorizes only session discovery, booking, and customer-owned history. Cancellation, doctor queue operations, profile creation, database access, migration execution, and frontend integration remain out of scope.

## DEC-025 — Approve cancellation and doctor queue stage contract

- **Date:** 4 December 2026
- **Decision maker:** User.
- **Status:** APPROVED FOR APPLICATION IMPLEMENTATION; NO SCHEMA OR DATABASE CHANGE.
- **Routes:** `POST /api/v1/appointments/{appointmentId}/cancel`; `GET /api/v1/doctor/sessions/{sessionId}/appointments`; `PATCH /api/v1/doctor/appointments/{appointmentId}/status` with a `status` field. The queue uses the existing paginated response.
- **Cancellation payment semantics:** `appointments.payment_status` remains `pending` and remains authoritative for cancellation eligibility. If an optional `payments` row exists and is `pending`, update it to `cancelled` in the same transaction that sets appointment status to `CANCELLED` and records `cancelled_at`. If that row is not pending, reject without updates. No payment row is required. This preserves the distinct meanings/vocabularies in V2; it does not claim both status columns have identical values.
- **Doctor lifecycle:** Reception, not the doctor endpoint, sets `ARRIVED`. A doctor may move PHYSICAL `ARRIVED` to `IN_CONSULTATION`, ONLINE `BOOKED` directly to `IN_CONSULTATION`, and `IN_CONSULTATION` to `COMPLETED`. `NO_SHOW` may be set only before consultation from PHYSICAL `BOOKED`/`ARRIVED` or ONLINE `BOOKED`. Other transitions are rejected.
- **Queue privacy:** Return patient ID and queue-operational fields only. Do not return `full_name_ciphertext` or other encrypted/private fields. Decrypted patient name is deferred until an approved patient-field decryption/key contract exists.
- **Boundary:** No migration, database access, SQL execution, frontend integration, payment-recording workflow, or deployment change is authorized by this decision.

## DEC-026 — Pin stage-specific Flyway migration targets and pre-merge CI safeguards

- **Date:** 6 December 2026
- **Decision maker:** User & Engineering Maintenance
- **Status:** IMPLEMENTED AND VERIFIED ON POSTGRESQL 18.
- **Context:** After `V7__prepare_booking_workflow.sql` was introduced on `feture/booking`, the GitHub Actions backend job failed in `StaffActivationPostgresMigrationTest.flywayBackfillsLegacyRowsBeforeApplyingV6` (`expected: <1> but was: <2>`) because the `throughV6` `Flyway` builder omitted `.target(MigrationVersion.fromVersion("6"))`, causing `throughV6.migrate()` to execute both `V6` and `V7`.
- **Decision:**
  1. Pin `.target(MigrationVersion.fromVersion("6"))` on `throughV6` in `backend/src/test/java/com/medichannel/backend/StaffActivationPostgresMigrationTest.java` so V5 -> V6 backfill validation remains isolated regardless of subsequent migrations (`V7+`), which are then applied and verified in `StaffActivationPostgresIntegrationTest`.
  2. Enforce four merge-to-`main` safeguards in `docs/team-onboarding.md`: (a) always pin `.target(...)` in stage-targeted Flyway migration tests, (b) never alter already-applied `V1`–`V7` migration files (add `V8+` instead to avoid checksum mismatch failures), (c) avoid introducing new unconfigured required Spring startup properties that break CI/hosting, and (d) run `backend/scripts/test-stage2d-postgres.ps1` and `backend/scripts/test-stage2e-postgres.ps1` locally before merging to `develop` or `main`.
- **Verification:** `backend/scripts/test-stage2d-postgres.ps1` (exit code 0; `StaffActivationPostgresMigrationTest`, `compatibility_tests.sql`, `StaffActivationPostgresIntegrationTest` 11/11, stage2d suite 195/195) and `backend/scripts/test-stage2e-postgres.ps1` (`RateLimitPostgresIntegrationTest` 11/11) passed against disposable PostgreSQL 18 instances.

## DEC-027 — Adopt an editorial healthcare frontend design system

- **Date:** 11 December 2026
- **Decision maker:** User-approved frontend redesign scope.
- **Status:** IMPLEMENTED AND VERIFIED IN LOCAL SOURCE/TEST/BROWSER SCOPE.
- **Decision:** Use a warm-neutral and forest-teal visual system with restrained amber accents, self-hosted Fraunces display typography, DM Sans interface typography, deliberate grid alignment, direct dividers, and modest component radii. Recompose the public experience around the real booking journey rather than generic SaaS cards, gradients, floating decorations, or repeated three-column templates.
- **Scope:** Apply the system to the public landing/search experience, authentication, role-shell navigation, dashboard headers, customer appointments, and doctor queue. Preserve existing Next.js routes, BFF contracts, authentication, authorization, booking/cancellation logic, realtime subscriptions, and API payloads.
- **Content boundary:** Use only existing application data for availability, queues, counts, and status. Do not present unverified clinical encryption, specialist verification, or live-system metrics as established.
- **Verification:** `npm test` passed 379 tests across 21 files; ESLint, TypeScript, secure process-only production build, `git diff --check`, and desktop/mobile browser checks passed. Live API-backed content was unavailable during browser verification, so it was evaluated through the existing loading/error states only.
- **Boundary:** No backend, database, migration, CI/CD, deployment, hosting, or infrastructure change is authorized by this decision.
