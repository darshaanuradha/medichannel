# MediChannel Technical Debt and Risks

**Review date:** 28 November 2026
**Requirements authority:** The user-selected populated [assignment specification](../assignment/assignment-specification.md). The user selected Section 15 over the conflicting DEP-002 row and DOCX API-hosting target; see the [decision log](./decision-log.md).
**Scope:** Repository/source review only by Copilot; Copilot did not access the database or live deployment. The user-supplied database evidence is described below and in the [database verification report](./database-verification-report.md).

## Critical — security and privacy

### Anonymous access and missing ownership enforcement

`backend/src/main/java/com/medichannel/backend/config/SecurityConfig.java` now uses stateless JWT authentication, allows login and health checks publicly, restricts the existing CRUD routes to the four canonical roles, and denies unmatched routes. CSRF, form login, and HTTP Basic are disabled. No MediChannel domain APIs or resource-ownership checks exist yet, so healthcare data workflows must not be exposed until those protections and denial tests are implemented.

### No clinical privacy boundary

There is no implementation restricting consultation notes, prescriptions, visit reasons, or chat to the customer and treating doctor. MANAGER and ADMIN must be denied this clinical content in both REST and WebSocket paths.

### Persisted-field encryption is not implemented

Schema fields named for ciphertext/HMAC are not evidence of encryption. Public CUSTOMER registration and the opt-in first-ADMIN bootstrap use the transactional `UserCreationService`, which normalizes email and prepares the AES-256-GCM envelope, email HMAC, and BCrypt hash for repository persistence. Synthetic database-backed CUSTOMER registration was locally verified on 28 November 2026; existing account data and the first-ADMIN bootstrap remain unverified. Do not claim current database fields or all existing records are encrypted. Encryption of other assignment-specified fields, NIC HMAC, and key rotation/custody operations remain outstanding.

The ADMIN bootstrap reads credentials only from `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL` and `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD`, with `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED=true` required to activate it. It is disabled by default and serializes attempts with a PostgreSQL transaction advisory lock. The user must inject these values through protected server environment configuration and remove them after the one-time run; no live bootstrap has been performed.

### Tracked database-password fallback

`backend/src/main/resources/application.properties` includes an inline database-password fallback. Its value is intentionally omitted. This conflicts with the assignment secret-handling requirement. Remediation requires an approved secret-safe configuration and rotation plan; no application/configuration change was made during this audit.

### Temporary HTTP demonstration transport exposure

The explicitly gated HTTP demonstration mode allows the browser to send credentials and the session JWT over plaintext HTTP. Secure-cookie defaults, server-side JWT validation, authorization, and CSRF/Origin checks remain in place, but they do not provide transport confidentiality. Production Origin checks require a canonical server-only `MEDICHANNEL_PUBLIC_ORIGIN`; the live runtime value and proxy routing remain unverified. Use synthetic accounts/data only and restore HTTPS with Secure cookies before real user or patient data is handled. The source change does not configure systemd, Nginx, or the live deployment.

## High — data integrity and required workflows

### Schema vocabulary and behavior conflicts

Source SQL conflicts with the selected assignment on role names (`patient`/`staff` versus CUSTOMER/MANAGER), online-session room nullability, session status OPEN, appointment statuses ARRIVED/IN_CONSULTATION, and history preservation. V3–V5 are verified applied on local `medichannel_dev`; other environments are unverified. Cascading foreign keys may remove history. Payment cardinality also needs confirmation.

**Evidence:** `backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql` and `database/schema.sql`. Resolve semantics before proposing a migration. Do not edit V1/V2 in place or run migrations without explicit approval.

### Lockout schema migration is pending

The login service implements the approved five-failure/15-minute lockout and the JPA entity maps `locked_until`. V4's nullable `public.users.locked_until TIMESTAMPTZ` was verified on local `medichannel_dev`; other environments and PostgreSQL lockout concurrency remain unverified.

### JWT revocation schema migration is pending

Issued access tokens include a random `jti`; the filter checks PostgreSQL revocation state on each accepted request, and logout revokes only the current token ID/expiry. V5's `public.revoked_tokens` and `expires_at` index were verified on local `medichannel_dev`. No raw JWT is stored. Application behavior, fail-closed lookup, and other environments remain unverified. No cleanup scheduler was added; a separately reviewed maintenance task can remove records after expiry because JWT expiry is checked before revocation lookup.

### No booking/session implementation

No appointment/session Java domain model, service, repository, or endpoint exists. A unique `(session_id, appointment_number)` constraint alone does not enforce capacity, number non-reuse, one active booking per customer/session, cutoffs, overlap prevention, or safe concurrent allocation.

### No STOMP/realtime implementation

The dependency is present, but no broker, endpoint, message mapping, client, authorization, reconnect behavior, or notification delivery was found. Implement only after identity and event/token contracts are approved.

### Database evidence is user-supplied; direct Copilot verification was not performed

On 28 November 2026, Copilot directly verified local `medichannel_dev` (`localhost:5432`) with read-only PostgreSQL catalog and `information_schema` queries: V1–V5 succeeded, the expected schema objects were present, and `users` had zero rows at query time. No user fields were queried. Other table contents and other environments remain unverified. No database changes were made for the ADMIN-bootstrap implementation.

## Medium — frontend, tests, and delivery

### UI shells are not domain workflows

Login/register forms and role route layouts are now connected through the Next.js BFF and locally verified. Booking, clinical, payment, notice, report, and other healthcare pages remain placeholders or static views. See [current-state.md](./current-state.md).

### Test coverage does not prove assignment behavior

Focused login, lockout, logout/revocation, email-HMAC, BCrypt, JWT, and ADMIN bootstrap unit tests exist and passed. On 28 November 2026, 144 selected backend tests passed and `BackendApplicationTests` passed with synthetic configuration; the real local BFF also passed synthetic registration/login/me/logout/revocation. No concurrency suite or healthcare-domain test suite was run. This task adds mocked frontend BFF/auth route tests; no browser-flow suite or live API behavior was tested. CI config includes Maven verification, TypeScript checking, lint, and frontend build; no recent CI result was independently checked. The assignment's 30-case test evidence is absent.

The new focused frontend tests use Vitest 4.1.12. `npm audit --omit=dev` reports zero production dependency vulnerabilities; the full audit reports seven moderate development-tree advisories through `typescript-eslint`/`minimatch`. No unrelated dependency upgrades were applied.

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
