# MediChannel Copilot Instructions

## Primary requirements authority

The university assignment is the primary product requirements source. The requested `docs/assignment/assignment-specification.md` was empty (0 bytes) when reviewed. The user explicitly authorized using `docs/IT404050 Assignment 2 - MediChannel Brief.docx` as its substitute. Until the Markdown specification is populated, follow the full DOCX brief and the verified trace in `docs/engineering/requirements-traceability.md`. If both assignment sources later contain content, identify conflicts and ask for resolution; do not silently select one.

Before substantial work, read:

- `docs/engineering/requirements-traceability.md`
- `docs/engineering/architecture.md`
- `docs/engineering/current-state.md`
- `docs/engineering/technical-debt.md`
- `docs/engineering/implementation-roadmap.md`

Treat assignment requirements as the target and current source as evidence of actual implementation. The architecture diagrams in engineering docs distinguish target from current; never describe target behavior as already built.

## 1. Project overview and technology restrictions

The assignment stack is Next.js frontend, Spring Boot REST/WebSockets backend, and PostgreSQL database. Do not introduce a different frontend framework, backend framework, database, or architectural platform without explicit approval. Existing React, TypeScript, Tailwind, Node.js runtime for Next.js handlers, Maven, and test/build tools support the required stack.

Verified versions/dependencies are in `frontend/package.json` and `backend/pom.xml`. A declared dependency (including WebSocket or Security) is not proof of an implemented feature. Current working application behavior is health checks and a CRUD demonstration; most MediChannel healthcare workflows are missing.

## 2. Repository and component responsibilities

- `frontend/app/`: Next.js App Router pages/layouts. Current patient/staff labels differ from assignment CUSTOMER/MANAGER; do not silently rename roles/routes.
- `frontend/components/`: reusable UI.
- `frontend/lib/api.ts`: shared fetch helper, currently used by the CRUD demo only.
- `backend/src/main/java/com/medichannel/backend/`: current health and CRUD-test Spring layers.
- `backend/src/main/resources/db/migration/`: Flyway V1/V2; `database/schema.sql` is the standalone schema.
- `backend/src/test/`: currently only a context-load test.
- `docs/engineering/`: architecture, current state, debt, roadmap, and traceability.
- `.github/workflows/ci.yml`: CI and current AWS-oriented frontend/backend deployment.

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

- Existing routes use `/api/v1`; confirmed paths are only health/database-health and `/crud-tests`.
- Do not invent MediChannel API endpoints. Define contracts from approved requirements before implementation.
- Implement BR-01 through BR-11 in Spring service logic and suitable database constraints. Maintain the exact bounds, cutoffs, estimate formula, status transitions, privacy rules, and Asia/Colombo time behavior in `requirements-traceability.md`.
- In particular, BR-03 must remain correct under concurrent last-slot bookings: numbers start at 1, never duplicate, are never reused, and do not exceed capacity.
- Use DTOs, validation, correct status codes, and pagination for long lists. Do not expose JPA entities as public API contracts by default.
- API routing in production is unverified: the CI build uses a relative `/api/v1` path but no proxy/rewrite is defined in repository source.
- No authentication token forwarding, pagination response shape, WebSocket destination names, or error envelope beyond the current CRUD example is established. Ask/record a decision instead of guessing.

## 5. Database and migration rules

- Flyway loads `classpath:db/migration`; JPA is configured to validate mapped entities.
- V1 creates the CRUD-test table. V2 and `database/schema.sql` describe 14 domain tables and 11 explicit indexes. Only the CRUD-test record is currently mapped as a JPA entity.
- Resolve assignment/schema conflicts before implementing against them: CUSTOMER/MANAGER versus patient/staff roles; online sessions without room versus non-null `room_id`; required OPEN/ARRIVED/IN_CONSULTATION statuses versus current check constraints; payment-table omission in the assignment's minimum list.
- Never edit an existing migration as a shortcut. Before proposing any migration change, explain existing-data impact, compatibility, rollout, and recovery. Obtain human approval before migration execution or destructive DB operations.
- Prefer reviewed, ordered migrations for approved changes; keep standalone schema and migrations reconciled. Do not claim a migration ran because its file exists.
- Use fictional seed data only; never use real NICs, phone numbers, or medical data.

## 6. Security, authentication, authorization, and privacy

The current security filter chain permits all requests and disables CSRF, form login, and HTTP Basic. Authentication, authorization, patient ownership, JWT handling, encryption, and WebSocket security are not implemented. Do not treat this configuration as acceptable for new protected features.

Assignment requirements:

- Four authenticated roles: CUSTOMER, DOCTOR, MANAGER, ADMIN; Guest is public. Confirm role vocabulary against the blank Markdown spec/DOCX source before changing current patient/staff labels or migrations.
- Signed expiring JWT in an HTTP-only, Secure cookie set by a Next.js Node.js route handler. The issuer, forwarding, validation, logout, and STOMP token hand-off details are not fully specified; do not invent them.
- Enforce all permissions in backend REST and each STOMP subscription/message. Enforce resource ownership, especially that a CUSTOMER cannot read or alter another CUSTOMER's profile, appointments, or medical records.
- MANAGER and ADMIN must never read consultation notes, prescriptions, reasons for visit, or chat. Only the patient and treating doctor can access the specified medical content.
- BCrypt password hashes only. AES-256-GCM with a random IV per value for the specified personal/medical fields; HMAC-SHA256 lookup hashes for email/NIC in separate columns.
- HTTPS and WSS in production; validate inputs, use JPA/parameterized access rather than SQL built from strings, render user text safely, and never log personal data, tokens, or stack traces.
- Encryption keys, JWT secret, and database password must come only from environment-based secret injection and must never be committed. A tracked database-password fallback is present in current properties; do not print its value. Propose secure remediation and rotation without exposing it.
- Never disable authentication, authorization, CSRF, validation, or other controls to make tests pass. Use synthetic data only.

## 7. Testing requirements

- Add focused tests for every implemented behavior; CI's current one context-load test, type checking, lint, and builds do not prove feature behavior.
- The assignment requires at least 30 documented test cases, including permissions, booking rules, encryption, and real-time behavior. Record setup, action, expected/actual result, and pass/fail; do not report unrun cases as passing.
- Test BR boundaries and concurrency, including simultaneous booking of the last number, number non-reuse, ownership, session/room overlap, exact time cutoffs, transitions, and timezone behavior.
- Test roles and privacy for REST and WebSocket, encryption/HMAC/password behavior, no sensitive logs/errors, STOMP payload length and reconnect, and DB/migration constraints.
- Test frontend flows for every role, field errors, loading/error/empty states, responsiveness, and direct route access. Type-check/build alone is not a browser-flow test.
- Run the smallest relevant test set, report exact commands and actual output, and distinguish passed/failed/blocked/not-run.

## 8. Git, academic integrity, and group work

- The brief requires branches and pull requests, at least 60 meaningful commits with contributions from every member, and work the group can explain. Do not manufacture commits or claim another person's work.
- The workflow targets PRs/pushes on `develop` and `main`; pushes to `main` can trigger production deployment. Treat main as production-impacting and obtain human approval before merge/push/deploy.
- No branch naming or branch-protection policy is verified; follow maintainer guidance.
- Use only fictional patient data, acknowledge external sources, and disclose AI tools and their use in assignment materials.
- Never commit credentials, secrets, environment files, private keys, test-account credentials, confidential peer-assessment data, or real patient information.
- Do not rewrite shared history, force-push, or create commits unless explicitly requested.

## 9. Deployment and CI/CD precautions

- Current README/CI describe AWS EC2 deployment for frontend/backend; CI does not provision PostgreSQL or define host service units/proxy routing.
- The assignment target is free hosting: PostgreSQL on Neon/Supabase, Spring API/WebSockets on Render Docker/Railway, frontend on Vercel, in that order. Treat these as target choices, not as already configured.
- Before claiming deployment, verify live frontend/API URLs, same-origin API routing or approved CORS, DB connectivity, HTTPS/WSS, and WebSocket behavior.
- Do not access production, deploy, alter host configuration, or run migrations without explicit authorization. Explain external prerequisites, affected artifacts, health checks, and rollback first.
- The actual live provider, TLS termination, routing, database version, and URL status are unverified. Do not publish host credentials or secret values.

## 10. Rules for AI agents

1. Read the assignment source and current engineering documents before substantial work. If the Markdown assignment spec is still empty, use the authorized DOCX brief and state that limitation.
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
