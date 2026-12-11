# MediChannel Technical Debt and Risks

**Review date:** 4 December 2026
**Requirements authority:** The user-selected populated [assignment specification](../assignment/assignment-specification.md). The user selected Section 15 over the conflicting DEP-002 row and DOCX API-hosting target; see the [decision log](./decision-log.md).
**Scope:** Repository/source review only by Copilot; Copilot did not access the database or live deployment. The user-supplied database evidence is described below and in the [database verification report](./database-verification-report.md).

## Critical — security and privacy

### Anonymous access and missing ownership enforcement

`backend/src/main/java/com/medichannel/backend/config/SecurityConfig.java` uses stateless JWT authentication, allows login, health checks, and public session discovery, restricts appointment booking/history/cancellation to CUSTOMER, and restricts doctor queue/status routes to DOCTOR. Customer appointment access is owner-scoped and doctor appointment access is session-owner-scoped, with focused tests. CSRF, form login, and HTTP Basic are disabled. Other healthcare APIs and resource-ownership checks do not exist; keep future workflows protected until their role/ownership policies and denial tests are implemented.

### No clinical privacy boundary

There is no implementation restricting consultation notes, prescriptions, visit reasons, or chat to the customer and treating doctor. MANAGER and ADMIN must be denied this clinical content in both REST and WebSocket paths.

### Persisted-field encryption is not implemented

Schema fields named for ciphertext/HMAC are not evidence of encryption. Public CUSTOMER registration and the opt-in first-ADMIN bootstrap use the transactional `UserCreationService`, which normalizes email and prepares the AES-256-GCM envelope, email HMAC, and BCrypt hash for repository persistence. Synthetic database-backed CUSTOMER registration was locally verified on 28 November 2026; existing account data and the first-ADMIN bootstrap remain unverified. Do not claim current database fields or all existing records are encrypted. Encryption of other assignment-specified fields, NIC HMAC, and key rotation/custody operations remain outstanding.

Stage 2B established versioned activation-code HMAC, staff display-name AES-256-GCM bound to user ID/field, and purpose-separated rate-limit-scope HMAC services. Their keys are independently configured and required at startup; startup rejects reused key material across these purposes and existing email crypto keys. Stage 2C integrates activation HMAC/display-name encryption into ADMIN staff creation; Stage 2D adds activation; Stage 2E adds PostgreSQL rate limiting and code reissue. The creation/display-name update sets `updated_at` before persistence, a defect found by the real PostgreSQL integration test. The final Stage 2E limiter suite passed 11 tests on a fresh PostgreSQL 18.6 cluster, and the final Stage 2D regression runner passed 1 migration, 8 activation PostgreSQL, and 186 focused regression cases. No database-backed encryption beyond the synthetic disposable test data, live deployment, or operational key rotation has been verified. Local secret-file configuration must be provisioned before starting the updated backend, and production secret injection/key custody remain unverified.

The ADMIN bootstrap reads credentials only from `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL` and `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD`, with `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED=true` required to activate it. It is disabled by default and serializes attempts with a PostgreSQL transaction advisory lock. The user must inject these values through protected server environment configuration and remove them after the one-time run; no live bootstrap has been performed.

### Tracked database-password fallback

`backend/src/main/resources/application.properties` includes an inline database-password fallback. Its value is intentionally omitted. This conflicts with the assignment secret-handling requirement. Remediation requires an approved secret-safe configuration and rotation plan; no application/configuration change was made during this audit.

### Temporary HTTP demonstration transport exposure

The explicitly gated HTTP demonstration mode allows the browser to send credentials and the session JWT over plaintext HTTP. Secure-cookie defaults, server-side JWT validation, authorization, and CSRF/Origin checks remain in place, but they do not provide transport confidentiality. Production Origin checks require a canonical server-only `MEDICHANNEL_PUBLIC_ORIGIN`; the live runtime value and proxy routing remain unverified. Use synthetic accounts/data only and restore HTTPS with Secure cookies before real user or patient data is handled. The source change does not configure systemd, Nginx, or the live deployment.

## High — data integrity and required workflows

### Schema vocabulary and behavior conflicts

V2 initially used lowercase account role values; V3 changes the check constraint to the canonical assignment roles. V1–V5 were verified up to date on local `medichannel_dev`; other environments and account records remain unverified. Remaining source-schema conflicts include online-session room nullability, session status OPEN, appointment statuses ARRIVED/IN_CONSULTATION, booking invariants, and history preservation. Cascading foreign keys may remove history. Payment cardinality also needs confirmation.

**Evidence:** `backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql` and `database/schema.sql`. Resolve semantics before proposing a migration. Do not edit V1/V2 in place or run migrations without explicit approval.

### Lockout schema is locally verified; concurrency is not

The login service implements the approved five-failure/15-minute lockout and the JPA entity maps `locked_until`. V4's nullable `public.users.locked_until TIMESTAMPTZ` was verified on local `medichannel_dev`; other environments and PostgreSQL lockout concurrency remain unverified.

### JWT revocation schema is locally verified; persistence behavior remains partially verified

Issued access tokens include a random `jti`; the filter checks PostgreSQL revocation state on each accepted request, and logout revokes only the current token ID/expiry. V5's `public.revoked_tokens` and `expires_at` index were verified on local `medichannel_dev`. Synthetic local logout/revocation was exercised, and focused unit tests passed. No raw JWT is stored. Concurrent PostgreSQL behavior and other environments remain unverified. No cleanup scheduler was added; a separately reviewed maintenance task can remove records after expiry because JWT expiry is checked before revocation lookup.

### Stage 2F request-time account and role validation is implemented

On 1 December 2026, the JWT filter was updated to perform a narrow read-only PostgreSQL projection lookup after JWT and JTI checks on every authenticated request. It rejects missing users, non-ACTIVE statuses, database-role mismatches, and database lookup failures. Database failures and revocation lookup failures return 503; invalid JWT/account state returns generic 401 with `Cache-Control: no-store`. Disposable PostgreSQL coverage observed immediate status/role changes. Shared, local `medichannel_dev`, production, and live multi-instance behavior remain unverified. No migration or schema change was needed.

### Stage 2E rate limiting is verified only on disposable PostgreSQL

The V6 `staff_activation_rate_limits` table now backs atomic, fixed-window counters for activation (10/15 minutes per socket-peer IP), ADMIN staff creation (5/hour per ADMIN ID and normalized target-email HMAC), and activation-code reissue (5/hour per ADMIN ID and target account ID). Upserts saturate at limit+1, persist only the purpose-separated, versioned scope HMAC and counter metadata, and run in `REQUIRES_NEW` so protected-operation failures do not refund an attempt. PostgreSQL integration tests cover concurrency, business rollback, threshold responses, and a bounded cleanup batch. No V7 was needed. Existing/shared/production databases and multiple live application instances have not been tested.

Operational caveats remain: no trusted-proxy configuration was verified, so forwarded headers are ignored and requests behind a reverse proxy may be grouped by the proxy's socket IP. All app instances must use the same active rate-limit key version; a mixed-version rollout partitions counters. Coordinate any active-key rotation so all instances switch together at an hourly UTC boundary, where the 15-minute and hourly fixed windows both reset. Cleanup is callable and deletes at most 1,000 expired rows, but is deliberately unscheduled; an operator must approve/configure its invocation. Activation POST attempts are counted before request-body validation; non-POST methods are not counted.

### Booking stages 1-2 require schema/profile/runtime verification

The backend maps patients, doctors, sessions, appointments, and payment transactions. It implements public session discovery, CUSTOMER booking/history/cancellation, and a DOCTOR-owned appointment queue with appointment status transitions. Booking requests a pessimistic session-row lock and computes the next number using the maximum across all statuses. Cancellation locks the owner-scoped appointment and any existing payment row, preserves the appointment number, and applies the approved pending-to-cancelled payment-transaction behavior atomically. Doctor status changes lock the appointment and verify the owning session.

The customer UI now browses bookable sessions, books with confirmation, shows the returned reference/number/estimate, lists paginated owned appointments, and confirms cancellation before refreshing history. The doctor UI shows a paginated queue and offers only DEC-025 status transitions, then refreshes after a successful update. Both use the allowlisted same-origin BFF, and the doctor queue renders patient ID only. No doctor-owned session-list API exists; the UI currently accepts a session ID and relies on backend ownership checks. Customer/specialisation filter choices, live availability/now-serving updates, and browser interaction tests remain absent.

The focused unit/MVC and mocked frontend test selections pass, but no PostgreSQL test verified native queries, row locks, cross-row transaction rollback, V7 constraints, or concurrent booking/cancellation/status changes. V2 alone is incompatible with the implementation's intended contract: it stores lowercase session/appointment statuses, requires `sessions.room_id`, and omits V7 constraints/indexes. V7 is present as source but was not executed or verified in this stage. Current CUSTOMER registration also creates no patient profile; booking/history/cancellation return a conflict until an independently created profile exists. No live backend or database behavior has been verified.

The doctor queue returns patient ID rather than name because `patients.full_name_ciphertext` has no corresponding patient-name decryption service or approved key contract. This is a deliberate privacy boundary and leaves the assignment's doctor-name display requirement incomplete. Reception-owned check-in, session start/end/call-next, and WebSocket updates also remain unimplemented. These are explicit follow-up blockers, not evidence that the APIs work against an existing database.

### Appointment and payment status fields intentionally differ on cancellation

DEC-025 makes `appointments.payment_status` authoritative for unpaid cancellation eligibility. On cancellation, it remains `pending`; an optional `payments` transaction in `pending` changes to `cancelled` in the same service transaction. These values represent appointment payment eligibility versus transaction state and are not required to be textually equal. A mismatched non-pending payment transaction causes cancellation to fail without updates. The database allows zero or one payment row per appointment. No payment-recording service exists; future payment writers must lock the appointment row before changing or inserting a transaction so they serialize with cancellation. These paths are covered only by unit tests, not PostgreSQL transaction/concurrency tests.

### No STOMP/realtime implementation

The dependency is present, but no broker, endpoint, message mapping, client, authorization, reconnect behavior, or notification delivery was found. Implement only after identity and event/token contracts are approved.

### Direct database verification has a limited scope

On 28 November 2026, a prior read-only Copilot verification checked local `medichannel_dev` (`localhost:5432`) with PostgreSQL catalog and `information_schema` queries: V1–V5 were up to date, the expected schema objects were present, and `users` had zero rows at query time. A subsequent synthetic local authentication test exercised registration/login/logout/revocation. Stage 2D.1 and Stage 2E separately used newly initialized PostgreSQL 18 clusters and dedicated databases, verified cluster/database identity before migrations, then stopped and removed their unique directories after confirming no remaining connections. No existing database was connected to for these tests. Shared/production environments remain unverified.

## Medium — frontend, tests, and delivery

### UI shells are not complete domain workflows

Login/register forms and role route layouts are connected through the Next.js BFF. Customer booking/history/cancellation and doctor queue/status pages now have mocked API/UI coverage, and the shared frontend was redesigned with a distinct editorial healthcare visual system. Manager reception now initializes `Now Serving` from the session response and continues to update it from realtime events. Desktop/mobile browser layout checks passed, but authenticated flows and live backend/database behavior remain unverified. Other clinical, payment, notice, report, manager, and admin healthcare pages remain placeholders or static views. The doctor session-list API is missing; the queue screen requires manual session ID entry until an approved list contract is implemented. See [current-state.md](./current-state.md).

### Staff listing and reissue UI have mocked coverage only; public activation UI remains absent

Stage 3C.2B adds ADMIN staff creation and a transient one-time activation-code display. Stage 3C.2C adds server-side paginated listing, status filters, loading/empty/error states, and refresh after creation. Stage 3C.2D adds pending-account code reissue, explicit confirmation, and a transient replacement-code display. The BFF does not persist activation codes or passwords and does not make these routes cacheable. These admin UI flows have no browser interaction tests or live-backend verification; the public staff activation UI and browser-flow evidence remain outstanding.

Stage 3C.2E.1 adds runtime validation for staff creation and listing responses and account-ID-scoped code invalidation. The lifecycle and validation are covered by Node-based mocked tests, not browser interaction or live-backend tests.

Stage 3B.1 adds bounded request reads and strict retry-header validation, but browser-flow and live-backend request-size behavior remain unverified.

### Test coverage does not prove assignment behavior

Focused login, lockout, logout/revocation, email-HMAC, BCrypt, JWT, and ADMIN bootstrap tests exist and passed. On 28 November 2026, backend `clean verify` passed 148 tests and `BackendApplicationTests` passed with synthetic configuration; the real local BFF also passed synthetic registration/login/me/logout/revocation. Final Stage 2D regression verification passed 1 migration test, 8 activation PostgreSQL tests, and 186 focused related regression tests. Stage 2E adds 11 real-PostgreSQL tests for limiter thresholds, scopes, HMAC privacy, atomic concurrency, business rollback, endpoint behavior, and cleanup; all passed. Booking/healthcare-domain concurrency and privacy suites remain absent. The frontend Vitest suite passes 382 tests across 24 files, including booking BFF/API validation, server-rendered UI state/privacy checks, the redesigned public journey, manager queue initialization, admin user-management tabs, and account-form styling contract; TypeScript, lint, and secure process-only production build checks pass. Desktop/mobile browser layout checks passed, while authenticated interactions and live API behavior remain unverified. CI config includes Maven verification, TypeScript checking, lint, and frontend build; no recent CI result was independently checked. The assignment's 30-case test evidence is still absent.

The focused frontend tests use Vitest 4.1.12. Prior `npm audit --omit=dev` reported zero production dependency vulnerabilities; the full audit reported seven moderate development-tree advisories through `typescript-eslint`/`minimatch`. No unrelated dependency upgrades were applied.

### Assignment hosting target and protected workflow need coordination

The selected Markdown Section 15 target specifies PostgreSQL on Neon/Supabase, API/WebSockets on AWS EC2, and frontend on Vercel. DEP-002 in that same specification and the DOCX instead name Render/Railway for the API. The existing workflow deploys backend/frontend artifacts to AWS hosts on successful `main` pushes; it does not provision PostgreSQL or deploy the frontend to Vercel. Preserve existing CI/CD and hosting; any deployment proposal requires explicit approval and an impact/risk/rollback plan.

### Branch naming differs between documentation and workflow

The current checkout/README use `dev`/`main`; `.github/workflows/ci.yml` triggers PRs and pushes on `develop`/`main`, with deployment gated to successful pushes to `main`. This mismatch is documented; no workflow change is authorized.

### Documentation claims required correction

The root README contained unsupported claims about completed healthcare features/live hosting and sensitive team/infrastructure details. This documentation synchronization corrects the implementation status and removes those details. Do not restore them without safe, verified evidence.

### Tracked Flyway diagnostic artifact needs safe review

`backend/flyway-error.txt` is tracked in the repository. Its contents were not inspected because it may contain stack traces or connection details. A maintainer should review it locally using secret-safe handling and ensure no credentials, tokens, personal data, or sensitive connection data are committed.

## External and deadline risks

Group contribution counts, live service health, provider limits, external report/slides/recording, role test accounts, and submission status are not verifiable from repository source. The assignment deadline is 5 December 2026; no completion estimate is asserted. Do not claim submission or deployment compliance without evidence.

See the [implementation roadmap](./implementation-roadmap.md) for prerequisite ordering and the [progress log](./progress.md) for tracked work and test evidence.
