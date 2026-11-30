# MediChannel Assignment Audit and Status

**Audit date:** 28 November 2026  
**Repository state at audit start:** branch `dev`, clean worktree, existing HEAD `82fd718`.  
**Scope:** Read-only implementation review; documentation synchronization only. No application source, tests, dependencies, migrations, runtime configuration, CI/CD, deployment, infrastructure, database records, assignment files, or Git history were changed. No commit or push was made.

## A. Executive assessment

**Overall assignment readiness: NOT READY.** The repository has a working web-stack foundation, authentication and CRUD demonstrations, security building blocks, a five-migration schema, and focused automated tests. The core healthcare workflows, complete data privacy boundary, real-time features, assignment test evidence, and several external submission requirements remain incomplete.

The populated [Markdown assignment specification](./assignment/assignment-specification.md) is the requirements authority selected by the user. For deployment, the user selected Section 15 over both the conflicting DEP-002 row in that Markdown file and the original DOCX recommendation. Both assignment files are preserved; the decision is recorded in [decision-log.md](./engineering/decision-log.md). The selected target conflicts with the protected existing workflow, so there is no authority to alter CI/CD, deployment, or hosting in this audit.

The detailed [requirements traceability matrix](./engineering/requirements-traceability.md) has **58 tracked requirement rows**:

| Status | Count |
|---|---:|
| COMPLETED AND VERIFIED | 0 |
| PARTIALLY IMPLEMENTED | 17 |
| NOT IMPLEMENTED | 33 |
| BLOCKED | 8 |
| IMPLEMENTED BUT NOT VERIFIED | 0 |
| NOT APPLICABLE | 0 |
| **Total** | **58** |

“Unverified” is not a separate traceability status. Runtime and external evidence gaps are represented under BLOCKED or within the relevant PARTIALLY IMPLEMENTED row and are not double-counted. No full assignment requirement has been shown to pass its complete acceptance criteria.

## B. Requirements and rubric baseline

The assignment expects Next.js, Spring Boot REST/WebSockets, and PostgreSQL; four authenticated roles (`CUSTOMER`, `DOCTOR`, `MANAGER`, `ADMIN`) plus public Guest; BR-01 through BR-11; RT-01 through RT-04; strict ownership and clinical-data privacy; encryption and password controls; at least 30 documented test cases; deployment and live-demo evidence; and a 4,000–6,000-word group report plus presentation artifacts. The deadline is **5 December 2026**.

The rubric allocates marks as follows. The readiness labels are evidence summaries, **not an estimated mark or grade**.

| Criterion | Weight | Audit readiness |
|---|---:|---|
| A. Database schema, constraints, indexes, seed data | 10 | PARTIAL |
| B. Spring API, layers, validation, statuses/errors | 12 | PARTIAL |
| C. Authentication, roles, authorization, ownership | 10 | PARTIAL |
| D. Encryption and security evidence | 12 | PARTIAL |
| E. Physical/online booking rules | 10 | MISSING |
| F. WebSocket features | 12 | MISSING |
| G. Next.js role pages and usability | 10 | PARTIAL |
| H. Feedback, notices, dashboards, reports | 5 | MISSING |
| I. Caching, performance, free hosting | 6 | BLOCKED/PARTIAL |
| J. Testing and documentation | 8 | PARTIAL |
| K. Presentation, live demo, questions | 5 | BLOCKED |
| **Total** | **100** | **Not scored** |

The assignment says “four roles” while listing Guest plus four authenticated roles. The project interprets Guest as public and unauthenticated. This report does not silently alter that source text.

## C. Verified repository implementation

### Technology and entry points

- Frontend manifest: Next.js 16.4.6, React 19.3.0, TypeScript, Tailwind CSS 4.3.3; Node.js 24 in CI.
- Backend manifest: Spring Boot 4.1.2, Java 25, Spring Security, JPA, validation, Flyway, PostgreSQL, and a declared WebSocket dependency.
- Implemented backend controllers provide health, database-health, CRUD-test, and authentication routes. Authentication routes include login, public CUSTOMER registration, current-user lookup, and logout.
- Spring Security is stateless: login/registration and health checks are public; current-user and logout require authentication; CRUD-test routes require one of the four canonical roles; unmatched paths are denied. These route rules do **not** implement per-resource ownership or clinical-data privacy.
- The frontend BFF uses same-origin Next.js Node.js handlers for authentication, CSRF, session retrieval, and an allowlisted CRUD surface. It forwards the JWT server-side, uses an HTTP-only session cookie, validates Origin and CSRF on unsafe requests, disables caching, and manually handles redirects. Production public Origin is explicitly configured; Host and forwarded headers are not trusted to derive it.
- Patient/staff route names map to the canonical CUSTOMER/MANAGER roles. The layouts enforce roles for navigation, but the pages are not healthcare workflows. Several routes return no page or generic placeholders; dashboards contain fixed numbers rather than live data.

### Source evidence anchors

- [Spring authorization rules](../backend/src/main/java/com/medichannel/backend/config/SecurityConfig.java#L29), [authentication controller routes](../backend/src/main/java/com/medichannel/backend/controller/AuthenticationController.java#L27), [CRUD controller routes](../backend/src/main/java/com/medichannel/backend/controller/CrudTestController.java#L15), and [JWT filter](../backend/src/main/java/com/medichannel/backend/security/JwtAuthenticationFilter.java#L20).
- [Email encryption service](../backend/src/main/java/com/medichannel/backend/service/EmailEncryptionService.java#L19), [transactional user creation](../backend/src/main/java/com/medichannel/backend/service/UserCreationService.java#L16), and the [User](../backend/src/main/java/com/medichannel/backend/entity/User.java#L12), [revoked-token](../backend/src/main/java/com/medichannel/backend/entity/RevokedToken.java#L9), and [CRUD-record](../backend/src/main/java/com/medichannel/backend/entity/CrudTestRecord.java#L6) entity mappings.
- [BFF public-origin and backend URL validation](../frontend/lib/server-bff.ts#L51), [cookie configuration](../frontend/lib/server-bff.ts#L84), and [request forwarding options](../frontend/lib/server-bff.ts#L148). The [CRUD catch-all](../frontend/app/api/v1/%5B...path%5D/route.ts#L1), [CSRF route](../frontend/app/api/v1/auth/csrf/route.ts#L1), [registration route](../frontend/app/api/v1/auth/register/route.ts#L9), [login route](../frontend/app/api/v1/auth/login/route.ts#L14), [session route](../frontend/app/api/v1/auth/me/route.ts#L11), and [logout route](../frontend/app/api/v1/auth/logout/route.ts#L12) show the implemented BFF surface.
- [V2 domain schema and indexes](../backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql#L2), [V1 CRUD table](../backend/src/main/resources/db/migration/V1__create_crud_test_records.sql#L1), and [V5 revocation table](../backend/src/main/resources/db/migration/V5__create_revoked_tokens.sql#L1). [Hibernate validation](../backend/src/main/resources/application.properties#L9) and [Flyway configuration](../backend/src/main/resources/application.properties#L11) preserve `ddl-auto=validate` and migration-based initialization.

### Backend and database

- V1 creates the CRUD-test table. V2 defines 14 MediChannel domain tables and 11 explicit indexes. V3 changes the role check to canonical values; V4 adds `users.locked_until`; V5 adds JWT revocation storage. JPA maps only the CRUD record, user, and revoked-token entities. The other domain tables have no mapped entity/service/controller workflows.
- Prior read-only evidence recorded V1–V5 up to date on local `medichannel_dev` on 28 November 2026, with JPA validation successful and no migration run during that verification. The local `users` table had zero rows at that query time. This does not establish other databases or later records. The current audit did not access a database.
- `database/schema.sql` remains a V2 domain-schema snapshot and does not include V3–V5. SQL tables, constraints, and ciphertext-named columns do not prove application behavior.
- Remaining important schema gaps include: `sessions.room_id` is non-null even for online sessions; required OPEN/ARRIVED/IN_CONSULTATION lifecycle values do not match the V2 checks; capacity/duration bounds, overlap prevention, active-booking uniqueness, race-safe allocation, number non-reuse, and status-based history retention are not implemented. Some foreign keys cascade. Payments are present in schema even though omitted from the assignment’s minimum-table list; payment cardinality needs confirmation.
- `application.properties` contains a tracked database-password fallback. Its value is intentionally not displayed. No environment file or secret value was inspected. Remediation and rotation require a safe, separately approved plan.

### Authentication and security

Implemented foundations include RS256 JWT issuance/validation, random token IDs and server-side revocation, BCrypt password hashing, five-failure/15-minute lockout logic, fixed-role public CUSTOMER registration, opt-in first-ADMIN bootstrap, AES-256-GCM email encryption, and HMAC-SHA256 email lookup. The BFF provides cookie, CSRF/Origin, and bounded forwarding protections. These are meaningful partial implementations, not full assignment security compliance.

Not implemented or incomplete: customer profile fields and NIC/phone validation; administrative staff lifecycle and forced password changes; ownership checks for customer/doctor resources; clinical-data denial for MANAGER/ADMIN; encryption/HMAC for NIC, phone, address, DOB, consultation, and chat fields; immutable audit events; key custody/rotation operations; and assignment-specific security evidence. The first-ADMIN bootstrap has focused tests but was not run against a database.

The temporary HTTP demonstration is a source-level exception with strict configuration gates and an exact backend allowlist. It does not protect credentials or session tokens in transit. Use synthetic data only and restore HTTPS/WSS with Secure cookies before any real user or patient information is handled. Production runtime configuration and public proxy routing remain unverified.

## D. Assignment-to-implementation mapping

| Requirement area | Assignment target | Verified current state | Gap/status |
|---|---|---|---|
| Guest discovery (FR-01) | Search doctors/sessions and notices with current availability | Public landing route only; no domain search API | NOT IMPLEMENTED |
| CUSTOMER profile/auth (FR-02/03) | Required profile fields, validation, secure login, own-profile management | Login/register/logout/me flow; registration accepts only email/password and creates CUSTOMER | PARTIAL; profile and NIC/phone flows absent |
| Booking, queue, cancellation (FR-04–06; BR-01–08) | Physical/online booking, safe numbers, estimates, cutoff, ownership, retention | Schema only; no appointment/session Java domain model or API/service | NOT IMPLEMENTED |
| Consultation/medical history/feedback (FR-07/08) | Private consultation, summary, prescription, one rating/comment | Tables only; no implementation | NOT IMPLEMENTED |
| Notifications (FR-09; RT-04) | Correct recipient-specific events | Notification table only; no publisher/client | NOT IMPLEMENTED |
| DOCTOR work (FR-10/11) | Own sessions/patients, state transitions and queue | Role route shells only | NOT IMPLEMENTED |
| MANAGER work (FR-12–15) | Session/reception/payment/walk-ins/notices/reports | Static/empty routes; no business APIs | NOT IMPLEMENTED |
| ADMIN work (FR-16/17) | Account lifecycle and immutable audit trail | First-admin bootstrap only; no staff management/audit writer | NOT IMPLEMENTED |
| Realtime (RT-01–04, RT-SEC) | Secured STOMP queue, chat, notifications, reconnect, WSS | WebSocket dependency declared; no broker, handler, client, or authorization | NOT IMPLEMENTED |
| Database (TR-02; BR-11) | Assignment-aligned constraints, seed data, schema/ERD, retention | V1–V5 local schema evidence; partial JPA mapping; no fictional seed script found | PARTIAL |
| API (TR-03) | DTOs, validation, statuses, errors, pagination, authorization | CRUD/auth foundations; broad runtime-to-404 handler; no domain API or pagination | PARTIAL |
| Frontend (TR-04) | Complete responsive role workflows and field/loading/error/empty states | Auth and CRUD flows; route shells/placeholders and static dashboard values | PARTIAL |
| Security/encryption (SEC-01–10) | HTTPS/WSS, full-field crypto, ownership/privacy, audit, safe errors | Several tested authentication/email foundations; broader controls absent; tracked DB fallback | PARTIAL/BLOCKED |
| Deployment (TR-06; DEP-001) | Section 15 target and verified live paths | Protected workflow deploys artifacts to AWS; no live check in this audit | BLOCKED/PARTIAL |
| Testing/deliverables (TEST/DEL/PRES) | 30+ documented cases, report, slides, recording, role demo | Focused tests and engineering docs; no 30-case results report or deliverable package found | PARTIAL/BLOCKED |

The [traceability matrix](./engineering/requirements-traceability.md) contains the detailed IDs, acceptance criteria, source evidence, and suggested tests for all 58 tracked rows.

## E. Architecture, schema, and evidence conflicts

1. **Deployment decision:** Section 15 selects PostgreSQL on Neon/Supabase, API/WebSockets on three AWS EC2 servers, and frontend on Vercel. DEP-002 and the original DOCX instead name Render/Railway for the API. The user selected Section 15; both sources remain unchanged.
2. **Protected pipeline conflict:** `.github/workflows/ci.yml` deploys backend/frontend artifacts to AWS and does not provision PostgreSQL or deploy the frontend to Vercel. The workflow triggers on `develop`/`main`, while the checked-out branch is `dev`. It was inspected read-only and not changed.
3. **Runtime routing:** no Nginx or systemd configuration files were found in the repository. The frontend README documents a proposed external runtime environment file, but that is not proof the live service uses it. No endpoint, AWS host, Nginx, or systemd service was contacted in this audit.
4. **API/ER artifact:** `docs/API & ER.docx` exists, but local DOCX text extraction failed because the file was not a readable ZIP/OOXML archive. Its contents cannot be treated as a verified API contract from this audit. The original assignment DOCX remains preserved and is not substituted for the user-selected populated Markdown specification.
5. **Current role labels:** auth uses canonical roles, while frontend route names retain patient/staff labels. The shared auth contract maps CUSTOMER→patient and MANAGER→staff; no silent route rename is made.
6. **Schema:** V2 role values were superseded by V3 in the verified local database. Other conflicts about room nullability, lifecycle statuses, business constraints, cascades, and payment cardinality remain.
7. **Environment examples:** `frontend/.env.local.example` still contains the legacy `NEXT_PUBLIC_API_URL` name; the current BFF uses server-only `MEDICHANNEL_BACKEND_URL`. The protected workflow also supplies an obsolete `NEXT_PUBLIC_API_URL` build value. Neither was modified.
8. **Instructions file:** `.github/copilot-instructions.md` still contains legacy descriptions that the current Spring Security chain permits all requests and authentication is unimplemented. It was not changed; maintainers should reconcile it with verified source before future automated work.

## F. Tests and verification

### Run during this audit

| Command | Result |
|---|---|
| `Set-Location frontend; npm test` | **PASS** — 3 test files, 68 tests passed, 0 failures; Vitest 4.1.12. Tests use mocks; they do not contact EC2 or the backend. |

### Existing recorded evidence, not rerun in this audit

- Backend `.\mvnw.cmd clean verify`: **148 passed, 0 failures, 0 errors, 0 skipped**, recorded on 28 November 2026. `BackendApplicationTests` used synthetic properties; local Flyway reported V1–V5 up to date and ran no migration.
- Focused backend auth/security tests, email encryption/HMAC, JWT, lockout, registration, and admin bootstrap tests have recorded passing results; these do not prove all role/ownership policies, booking concurrency, full-field persisted encryption, or WebSockets.
- TypeScript, lint, and frontend build passed in the previous 28 November verification record; these checks were not rerun for this documentation audit.
- Prior local synthetic registration/login/me/logout/revocation smoke evidence is recorded in project progress. It was not rerun here.
- `git diff --check`: **PASS** — no whitespace errors after documentation edits.

The assignment requires at least 30 documented cases with setup, action, expected result, actual result, execution method, and pass/fail/blocked/not-run. No such complete evidence matrix was found. Focused automated tests are not equivalent to that deliverable. No browser-flow suite, concurrent last-slot test, WebSocket security test, live deployment test, CI run, or production database test was performed during this audit.

### Git and group-work evidence

Read-only inspection found 65 commits reachable from local HEAD, 55 non-merge commits, and two recorded author identities. This does not establish 60 meaningful commits, PR usage, branch protection, or participation from every required group member. The user reports one active developer, while the assignment calls for a 4–5 person group. The discrepancy needs course/maintainer resolution; no commits were created or rewritten.

## G. Documentation consistency work

The following maintained documents were reconciled with source and the recorded verification evidence:

- [README.md](../README.md): corrected auth routes, JPA mappings, migration/test state, and requirement status.
- [current-state.md](./engineering/current-state.md): corrected BFF, cookie, route protection, migration and test descriptions.
- [architecture.md](./engineering/architecture.md): corrected current auth flow, role mapping, security, database mapping, and crypto status.
- [technical-debt.md](./engineering/technical-debt.md): corrected local DB evidence and migration/test status while retaining concurrency/privacy risks.
- [requirements-traceability.md](./engineering/requirements-traceability.md): corrected stale auth, security, frontend, database, and Git evidence.
- [database-verification-report.md](./engineering/database-verification-report.md): distinguished the older user-supplied dump from later direct local V1–V5 verification.
- [authentication-security-contract.md](./engineering/authentication-security-contract.md): synchronized the approved BFF/cookie/Origin implementation and remaining acceptance work.
- [implementation-roadmap.md](./engineering/implementation-roadmap.md), [decision-log.md](./engineering/decision-log.md), and [progress.md](./engineering/progress.md): recorded current blockers, evidence boundaries, and next gate.
- [frontend README](../frontend/README.md) was inspected and remains consistent with the server-only BFF design; its local environment template caveat is noted above.

The assignment Markdown and original DOCX were not changed. The `docs/API & ER.docx` and SSH guide were not changed. Protected workflow, code, tests, environment values, database, deployment, and infrastructure were not changed.

## H. Readiness risks and what is not realistic to claim

- **Critical:** no healthcare workflow is complete; no booking, queue, consultation, medical-record, payment, notification, or report behavior is implemented.
- **Critical:** object ownership and clinical privacy are absent. Do not expose clinical endpoints or use real patient information.
- **Critical:** HTTPS/WSS, production runtime environment injection, same-origin/proxy routing, and the selected Section 15 hosting target are not verified. The temporary HTTP demo is synthetic-data-only.
- **High:** booking invariants, race-safe last-slot allocation, number non-reuse, timezone boundaries, and retained-history behavior are unimplemented.
- **High:** encryption is integrated only for email on user creation; the assignment's other personal/medical fields and NIC HMAC are missing.
- **High:** no 30-case results matrix or required report/slides/recording/role-account submission evidence is present.
- **High:** 55 non-merge commits are below the 60 meaningful-commit requirement if non-merge changes are used as the conservative candidate count; meaningfulness and group contribution cannot be inferred. The recorded author count is not evidence of group compliance.
- **High:** one tracked DB password fallback needs secure removal/rotation through an approved process; its value is not disclosed here.
- **Schedule:** the 5 December deadline is seven days after this audit date. Completing the full assignment safely in that time is not a defensible assumption. Do not cut authorization, privacy, encryption, or verification corners to claim breadth.

## I. Practical priorities (P0–P3)

| Priority | Work | Dependencies and evidence |
|---|---|---|
| P0 | Resolve the group/commit expectation and Section 15 versus protected AWS workflow with the course/maintainer. | Written decision; record in decision log and update traceability/roadmap. Preserve the assignment files and CI/CD. |
| P0 | Plan secure replacement/rotation for the tracked database-password fallback and verify external production runtime configuration only through authorized, secret-safe operations. | Separate approval, impact/rollback plan, and no secret values in source or logs. |
| P1 | Approve the first domain vertical-slice contract and enforce backend ownership/privacy before adding protected healthcare endpoints. | No invented path, DTO, role mapping, or schema. Require negative authorization tests before exposing data. |
| P1 | Resolve remaining schema/BR decisions, then design a session/booking slice. | Migration proposal needs existing-data impact, compatibility, rollout, recovery, and explicit approval. Test cutoffs, capacity, no reuse, concurrency, and Asia/Colombo behavior. |
| P2 | Implement connected role workflows and secured STOMP events after backend contracts and identity/privacy are proven. | Browser role/field/state tests; REST and WebSocket denial tests; payload/reconnect tests. |
| P3 | Complete >=30-case evidence, assignment report, slides, recording, role walkthrough, and approved deployment verification. | Record only executed results; preserve existing CI/CD; verify live HTTPS/WSS and routing before claiming deployment. |

### One immediate next task

**Obtain a written course/maintainer decision on group/commit compliance and the Section 15 target versus the protected deployment workflow, then approve one first domain-slice API/schema contract.** Until that decision exists, change only [decision-log.md](./engineering/decision-log.md), [requirements-traceability.md](./engineering/requirements-traceability.md), and [implementation-roadmap.md](./engineering/implementation-roadmap.md). This is a decision/documentation gate: no application test is appropriate yet; run `git diff --check` after recording the response. Do not begin a second task before approval.

## J. Final verification boundary

This audit distinguishes assignment target, source implementation, historical test evidence, prior local database verification, and unverified deployment state. It does not assert assignment compliance, a passing recent GitHub Actions run, live production availability, current state of non-local databases, a completed group contribution requirement, or submission of external materials.

## Documentation status correction — 30 November 2026

The environment-template statement in section E.7 above records an earlier repository state. At this update, `frontend/.env.local.example` is not present in the tracked tree; the current frontend template is [`frontend/.env.example`](../frontend/.env.example). The CI workflow still supplies the obsolete, unused `NEXT_PUBLIC_API_URL` value. No workflow or environment file was changed.

The current JWT path is `JwtProperties` (`@ConfigurationProperties`), enabled by `JwtConfiguration` and consumed by `JwtService`. `run-local.ps1` loads the PEM files and sets `MEDICHANNEL_SECURITY_JWT_PRIVATEKEYPEM` / `...PUBLICKEYPEM`; the template and backend README use underscore-separated PEM names. No repository test verifies either environment-variable spelling through Spring Boot binding. See the [local secrets guide](./local-development-secrets.md); this documentation does not claim the spellings are interchangeable.

The Copilot instructions and component READMEs were updated after this audit to reflect the current authentication routes, focused tests, launcher behavior, and remaining healthcare-workflow gaps. This does not change application behavior or replace the historical audit findings above.
