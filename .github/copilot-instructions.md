# MediChannel Copilot Instructions

## Primary requirements authority

The populated `docs/assignment/assignment-specification.md` is the requirements source for this audit. For deployment, the user explicitly selected its Section 15 over both its conflicting DEP-002 row and the original DOCX's Render/Railway target. Preserve both assignment files; record conflicts and the user's decisions in `docs/engineering/decision-log.md`. Do not silently substitute one source for the other.

Before substantial work, read:

- `docs/engineering/requirements-traceability.md`
- `docs/engineering/architecture.md`
- `docs/engineering/current-state.md`
- `docs/engineering/progress.md`
- `docs/engineering/technical-debt.md`
- `docs/engineering/implementation-roadmap.md`
- `docs/engineering/decision-log.md`

Treat assignment requirements as the target and current source as evidence of actual implementation. The architecture diagrams in engineering docs distinguish target from current; never describe target behavior as already built.

## 1. Project overview and technology restrictions

The assignment stack is Next.js frontend, Spring Boot REST/WebSockets backend, and PostgreSQL database. Do not introduce a different frontend framework, backend framework, database, or architectural platform without explicit approval. Existing React, TypeScript, Tailwind, Node.js runtime for Next.js handlers, Maven, and test/build tools support the required stack.

Verified versions/dependencies are in `frontend/package.json` and `backend/pom.xml`. A declared dependency (including WebSocket or Security) is not proof of an implemented feature. Current source includes health checks, authentication, and a CRUD demonstration; most MediChannel healthcare workflows are missing.

## 2. Repository and component responsibilities

- `frontend/app/`: Next.js App Router pages/layouts. Current patient/staff labels differ from assignment CUSTOMER/MANAGER; do not silently rename roles/routes.
- `frontend/components/`: reusable UI.
- `frontend/lib/api.ts`: shared fetch helper, currently used by the CRUD demo only.
- `backend/src/main/java/com/medichannel/backend/`: current health, CRUD-test, and authentication/JWT Spring layers.
- `backend/src/main/resources/db/migration/`: Flyway V1-V5; `database/schema.sql` is a standalone V2 domain-schema snapshot and does not include V3-V5.
- `backend/src/test/`: focused authentication, JWT, encryption/HMAC, security, bootstrap, exception, and application-context tests.
- `docs/engineering/`: architecture, current state, debt, roadmap, progress, decisions, and traceability.
- `.github/workflows/ci.yml`: CI and existing AWS-oriented frontend/backend deployment. Treat it as protected and read-only without explicit approval.

Inspect relevant source, configuration, migrations, and tests before proposing or changing code. Do not infer implemented behavior from a route, mock dashboard, table, README, or dependency.

## 3. Coding standards

### Next.js and TypeScript

- Use the existing App Router and shared component patterns; keep TypeScript strict and use existing lint/type-check commands.
- Build bound forms with client/server validation, field-level errors, and loading/error/empty states as required by the assignment.
- Keep authorization and patient-data ownership decisions on the server. Client-side route protection is only a usability layer.
- Use one shared API helper. Verify real contracts before adding calls; do not invent URLs, payloads, response fields, or cookie/token forwarding.
- Keep the required Next.js authentication route handler in the Node.js runtime if implementing the assignment cookie flow.
- Do not render static values as if they were live system data.

### Spring Boot and Java

- Follow the existing `controller -> service -> repository -> entity/DTO` separation and constructor-injection conventions.
- Put business rules and transaction boundaries in services; use Bean Validation and `@Valid` at request boundaries.
- Use persistence constraints as an additional integrity layer, not a replacement for service validation and authorization.
- Define correct, consistent JSON error/status behavior, including the assignment's required 200/201/204/400/401/403/404/409 cases.
- Existing broad `RuntimeException` to 404 handling is not a pattern to copy without review.

### PostgreSQL

- Follow existing lowercase snake_case, explicit relational constraints, and named-index conventions where appropriate.
- Use numeric types for money. Use only fields/types justified by the assignment or approved design; do not invent schema.
- Preserve historical records with status changes where required; review cascade/delete behavior against BR-11.
- Keep schema, JPA mappings, validation, and migration history consistent.

## 4. API and business-rule conventions

- Existing routes use `/api/v1`; confirmed paths include health/database-health, authentication (`/auth/*`), and the `/crud-tests` demonstration. Do not invent healthcare endpoints.
- Do not invent MediChannel API endpoints. Define contracts from approved requirements before implementation.
- Implement BR-01 through BR-11 in Spring service logic and suitable database constraints. Maintain the exact bounds, cutoffs, estimate formula, status transitions, privacy rules, and Asia/Colombo time behavior in `requirements-traceability.md`.
- In particular, BR-03 must remain correct under concurrent last-slot bookings: numbers start at 1, never duplicate, are never reused, and do not exceed capacity.
- Use DTOs, validation, correct status codes, and pagination for long lists. Do not expose JPA entities as public API contracts by default.
- API routing in production is unverified: the CI build uses a relative `/api/v1` path but no proxy/rewrite is defined in repository source.
- The implemented Next.js BFF forwards backend-issued JWTs server-side for current authentication/CRUD calls. No pagination response shape, WebSocket token hand-off/destination names, or global error envelope beyond current routes is established. Ask/record a decision instead of guessing.

## 5. Database and migration rules

- Flyway loads `classpath:db/migration`; JPA is configured to validate mapped entities.
- V1 creates the CRUD-test table. V2 and `database/schema.sql` describe 14 domain tables and 11 explicit indexes; V3-V5 add auth-related changes not reflected in the standalone schema. JPA maps the CRUD record, user, and revoked-token entities; other domain tables remain unmapped.
- Resolve assignment/schema conflicts before implementing against them: CUSTOMER/MANAGER versus patient/staff roles; online sessions without room versus non-null `room_id`; required OPEN/ARRIVED/IN_CONSULTATION statuses versus current check constraints; payment-table omission in the assignment's minimum list.
- Never edit an existing migration as a shortcut. Before proposing any migration change, explain existing-data impact, compatibility, rollout, and recovery. Obtain human approval before migration execution or destructive DB operations.
- Prefer reviewed, ordered migrations for approved changes; keep standalone schema and migrations reconciled. Do not claim a migration ran because its file exists.
- Use fictional seed data only; never use real NICs, phone numbers, or medical data.

## 6. Security, authentication, authorization, and privacy

Current implementation includes stateless JWT authentication, limited route authorization for health, authentication, and CRUD routes, email encryption/HMAC on the user-creation path, and Next.js BFF CSRF/Origin checks for unsafe requests. Unmatched backend routes are denied. These controls do not implement healthcare resource ownership, clinical-data privacy, all assignment-required field encryption, or WebSocket authorization. Do not describe those target controls as implemented.

Assignment requirements:

- Four authenticated roles: CUSTOMER, DOCTOR, MANAGER, ADMIN; Guest is public. Use the populated Markdown specification as the selected authority before changing current patient/staff labels or migrations.
- Spring issues and validates signed expiring JWTs. Next.js Node.js route handlers set an HTTP-only cookie and forward the token server-side for implemented BFF requests. The STOMP token hand-off is not implemented; do not invent its behavior.
- Enforce all permissions in backend REST and each STOMP subscription/message. Enforce resource ownership, especially that a CUSTOMER cannot read or alter another CUSTOMER's profile, appointments, or medical records.
- MANAGER and ADMIN must never read consultation notes, prescriptions, reasons for visit, or chat. Only the patient and treating doctor can access the specified medical content.
- BCrypt password hashes only. AES-256-GCM with a random IV per value for the specified personal/medical fields; HMAC-SHA256 lookup hashes for email/NIC in separate columns.
- HTTPS and WSS in production; validate inputs, use JPA/parameterized access rather than SQL built from strings, render user text safely, and never log personal data, tokens, or stack traces.
- Encryption keys, JWT secret, and database password must come only from environment-based secret injection and must never be committed. A tracked database-password fallback is present in current properties; do not print its value. Propose secure remediation and rotation without exposing it.
- Never disable authentication, authorization, CSRF, validation, or other controls to make tests pass. Use synthetic data only.

## 7. Testing requirements

- Add focused tests for every implemented behavior. Focused auth/security tests exist, but CI checks and the current suite do not prove complete assignment behavior.
- The assignment requires at least 30 documented test cases, including permissions, booking rules, encryption, and real-time behavior. Record setup, action, expected/actual result, and pass/fail; do not report unrun cases as passing.
- Test BR boundaries and concurrency, including simultaneous booking of the last number, number non-reuse, ownership, session/room overlap, exact time cutoffs, transitions, and timezone behavior.
- Test roles and privacy for REST and WebSocket, encryption/HMAC/password behavior, no sensitive logs/errors, STOMP payload length and reconnect, and DB/migration constraints.
- Test frontend flows for every role, field errors, loading/error/empty states, responsiveness, and direct route access. Type-check/build alone is not a browser-flow test.
- Run the smallest relevant test set, report exact commands and actual output, and distinguish passed/failed/blocked/not-run.

## 8. Git, academic integrity, and group work

- The brief requires branches and pull requests, at least 60 meaningful commits with contributions from every member, and work the group can explain. Do not manufacture commits or claim another person's work.
- The workflow is configured for PRs/pushes on `develop` and `main`; its deployment job is gated to successful pushes to `main`. The checked-out branch and README use `dev`, so document this mismatch and follow maintainer guidance. Do not edit the workflow.
- No branch-protection policy is verified; follow maintainer guidance.
- Use only fictional patient data, acknowledge external sources, and disclose AI tools and their use in assignment materials.
- Never commit credentials, secrets, environment files, private keys, test-account credentials, confidential peer-assessment data, or real patient information.
- Do not rewrite shared history, force-push, or create commits unless explicitly requested.

## 9. Deployment and CI/CD precautions

- The selected Markdown assignment target is Section 15: free services, with PostgreSQL on Neon or Supabase, Spring API/WebSockets on three AWS EC2 servers, then Next.js frontend on Vercel. The Markdown DEP-002 row and the DOCX instead name Render/Railway for the API; the user selected Section 15 for these conflicts.
- The existing workflow deploys backend/frontend artifacts to its AWS hosts on successful pushes to `main`; do not replace or disable it. It does not provision PostgreSQL or establish that a live database, frontend, or API is available.
- Before claiming deployment, verify live frontend/API URLs, same-origin API routing or approved CORS, DB connectivity, HTTPS/WSS, and WebSocket behavior.
- Do not access production, deploy, alter host configuration, or run migrations without explicit authorization. Explain external prerequisites, affected artifacts, health checks, and rollback first.
- The actual live provider, TLS termination, routing, database version, and URL status are unverified. Do not publish host credentials or secret values.

## Existing CI/CD, Hosting and Deployment Protection

MediChannel already has an established CI/CD pipeline, automatic deployment process, hosting infrastructure, and main/dev branch merge workflow.

These are existing, working project components and must be preserved.

MANDATORY RULES:

1. Never replace, redesign, or recreate the existing CI/CD pipeline.
2. Never disable or modify automatic deployment.
3. Never change existing hosting infrastructure or deployment targets.
4. Never modify GitHub Actions workflows or deployment scripts without explicit user approval.
5. Preserve the existing main/dev branch and merge workflow.
6. Do not change deployment secrets, environment variables, server configurations, or infrastructure settings.
7. Inspect existing deployment configuration when necessary, but treat it as read-only.
8. Any proposed deployment-related change must first include an explanation of its necessity, impact, risks, and rollback plan.
9. Obtain explicit user approval before making any deployment-related changes.

Priority: Preserve existing deployment functionality over introducing new infrastructure or tooling.

## 10. Rules for AI agents

1. Read the populated Markdown assignment specification and current engineering documents before substantial work. Keep the Section 15 versus DEP-002/DOCX conflict and the user's source selection explicit.
2. Inspect relevant source files and existing tests before proposing or changing code.
3. Never assume a feature exists because it appears in documentation, a UI page, database table, dependency, or configuration.
4. Never invent endpoints, database fields, environment-variable names, configuration, error contracts, role mappings, token forwarding, or WebSocket destinations. Identify unknowns and ask for a decision.
5. Clearly separate assignment target, verified implementation, assumptions, and recommendations.
6. Explain planned changes before substantial implementation. Ask for approval where security, privacy, schema, hosting, API, or product behavior decisions are material.
7. Do not modify application source or migrations when the request is documentation-only. Do not edit existing migrations without an impact explanation and approval.
8. Do not expose secrets; do not read environment files; never copy credential values into answers, tests, docs, or logs.
9. Do not make unrelated changes or disable security controls to pass tests.
10. Run relevant tests after approved implementation and report actual results; never claim checks passed if they were not run.
11. Preserve the assignment's 5 December 2026 deadline and freeze rule: do not change the live system or repository after the deadline until results are released.

## Project Progress Tracking Rules

MediChannel must follow a controlled, sequential Agentic Engineering workflow.

### Mandatory development lifecycle

1. Understand — Understand the task and assignment requirements.
2. Inspect — Inspect existing implementation, dependencies, database, and documentation.
3. Plan — Prepare an implementation plan before changing anything.
4. Approve — Wait for explicit user approval before implementation.
5. Implement — Implement only the approved scope.
6. Test — Execute relevant tests and verify actual results.
7. Review — Review security, code quality, and assignment compliance.
8. Track — Update project progress documentation.
9. Commit — Commit only after explicit user approval.

### Progress documentation

Maintain these project files:

- `docs/engineering/current-state.md`
- `docs/engineering/progress.md`
- `docs/engineering/implementation-roadmap.md`
- `docs/engineering/decision-log.md`
- `docs/engineering/technical-debt.md`

If a file does not exist, create it only when relevant to the completed task.

### Progress tracking requirements

- Record only work that has actually been implemented and verified.
- Never mark generated but untested code as completed.
- Use these statuses: NOT STARTED, IN PROGRESS, BLOCKED, PARTIALLY COMPLETED, COMPLETED.
- Record test names, execution results, and failures.
- Record files created, modified, or deleted.
- Record unresolved issues, technical debt, and dependencies.
- Record important architecture and implementation decisions with reasons.
- Keep the roadmap synchronized with actual implementation progress.
- Preserve previous progress history.
- Never claim assignment compliance without evidence.
- Do not mark a task completed just because its documentation exists.

### Session continuity

At the beginning of a new development task:

1. Read the relevant project instructions.
2. Read `current-state.md` and `progress.md`.
3. Check the relevant roadmap section.
4. Inspect the actual code before assuming previous work is complete.
5. Identify the next appropriate task.
6. Do not repeat completed work unnecessarily.

### Task completion protocol

Before finishing each task:

1. Update relevant progress documentation.
2. Update `current-state.md` when the actual implementation state changes.
3. Update `implementation-roadmap.md` when task status changes.
4. Update `decision-log.md` when a significant technical decision is made.
5. Update `technical-debt.md` when issues are discovered or resolved.
6. Run `git diff --check`.
7. Summarize completed work, tests, failures, and remaining tasks.
8. List all modified files.
9. Wait for user approval before starting another task.

### Safety and scope control

- Never modify unrelated files.
- Never perform destructive database operations without explicit approval.
- Never commit or push without explicit approval.
- Never expose credentials, secrets, or private environment variables.
- Never silently skip tests or report tests as passed without executing them.
- Never proceed to the next implementation task without user approval.
