# MediChannel Technical Debt and Risks

**Review date:** 27 November 2026
**Requirements authority:** The user-selected populated [assignment specification](../assignment/assignment-specification.md). The user selected Section 15 over the conflicting DEP-002 row and DOCX API-hosting target; see the [decision log](./decision-log.md).
**Scope:** Repository/source review only by Copilot; Copilot did not access the database or live deployment. The user-supplied database evidence is described below and in the [database verification report](./database-verification-report.md).

## Critical — security and privacy

### Anonymous access and missing ownership enforcement

`backend/src/main/java/com/medichannel/backend/config/SecurityConfig.java` permits all requests and disables CSRF, form login, and HTTP Basic. Authentication, role authorization, and patient-data ownership checks are absent. Do not expose protected healthcare APIs until backend enforcement and denial tests exist.

### No clinical privacy boundary

There is no implementation restricting consultation notes, prescriptions, visit reasons, or chat to the customer and treating doctor. MANAGER and ADMIN must be denied this clinical content in both REST and WebSocket paths.

### Encryption is not implemented

Schema fields named for ciphertext/HMAC are not evidence of encryption. No AES-256-GCM, per-value random IV, HMAC-SHA256, or BCrypt implementation was found in the inspected application source. Implement and test before claiming data protection.

### Tracked database-password fallback

`backend/src/main/resources/application.properties` includes an inline database-password fallback. Its value is intentionally omitted. This conflicts with the assignment secret-handling requirement. Remediation requires an approved secret-safe configuration and rotation plan; no application/configuration change was made during this audit.

## High — data integrity and required workflows

### Schema vocabulary and behavior conflicts

Source SQL conflicts with the selected assignment on role names (`patient`/`staff` versus CUSTOMER/MANAGER), online-session room nullability, session status OPEN, appointment statuses ARRIVED/IN_CONSULTATION, and history preservation. Cascading foreign keys may remove history. Payment cardinality also needs confirmation.

**Evidence:** `backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql` and `database/schema.sql`. Resolve semantics before proposing a migration. Do not edit V1/V2 in place or run migrations without explicit approval.

### No booking/session implementation

No appointment/session Java domain model, service, repository, or endpoint exists. A unique `(session_id, appointment_number)` constraint alone does not enforce capacity, number non-reuse, one active booking per customer/session, cutoffs, overlap prevention, or safe concurrent allocation.

### No STOMP/realtime implementation

The dependency is present, but no broker, endpoint, message mapping, client, authorization, reconnect behavior, or notification delivery was found. Implement only after identity and event/token contracts are approved.

### Database evidence is user-supplied; direct Copilot verification was not performed

The user reports a successful local PostgreSQL 18.6 read-only connection. Supplied query outputs report successful V1/V2 history and zero users at query time. Copilot inspected the supplied schema-only dump as a file and compared it with V1/V2 and `database/schema.sql`; the structures match. Copilot did not connect to PostgreSQL or execute SQL. The dump's origin/capture time and currentness are not independently verified, it contains no row data, and current data in other tables or environments is not established by the supplied evidence. See [database-verification-report.md](./database-verification-report.md).

## Medium — frontend, tests, and delivery

### UI shells are not domain workflows

Login/register forms are inert, role routes are not server protected, several pages are placeholders, and dashboard figures are static. Only the CRUD demo is connected through the shared API helper. See [current-state.md](./current-state.md).

### Test coverage does not prove assignment behavior

Only `BackendApplicationTests.contextLoads` was found. No frontend unit/browser test runner or domain tests exist. CI config includes Maven verification, TypeScript checking, lint, and frontend build; no recent CI result was independently checked. The assignment's 30-case test evidence is absent.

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
