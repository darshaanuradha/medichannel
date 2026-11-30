# MediChannel Implementation Roadmap

## Planning basis

The populated [assignment specification](../assignment/assignment-specification.md) is the user-selected requirements authority for this audit. The user selected its Section 15 free-service deployment target over its conflicting DEP-002 row and the original DOCX; see the [decision log](./decision-log.md). The assignment deadline is **5 December 2026**. Do not invent completion dates or represent proposed work as completed.

The repository currently has health checks and a CRUD demonstration; most healthcare workflows are absent. The user-supplied schema-only dump was structurally reconciled with V1/V2 and `database/schema.sql`. Direct read-only queries verified V1–V5 and zero users on local `medichannel_dev` at `localhost:5432`; other table contents and environments are not established. Deployment state remains unverified. Preserve the existing CI/CD workflow and hosting configuration unless the user explicitly approves a change.

The fresh 30 November 2026 rescan is summarized in [team-onboarding.md](../team-onboarding.md) and the role-based [master-team-task-allocation.md](../team-tasks/master-team-task-allocation.md). The older [team-work-allocation.md](./team-work-allocation.md) is preserved as historical planning material; use the master allocation and its linked role contracts for current ownership. None of these planning documents changes implementation status.

## Ordered work

| Priority | Work item | Status | Dependencies and exit evidence |
|---|---|---|---|
| P0 | Obtain written course/maintainer clarification for group-size and commit expectations, and the selected Section 15 target versus the protected deployment workflow; then approve one first domain-slice contract. | BLOCKED | The assignment requires a 4-5 member group and 60 meaningful commits; local history has 65 reachable commits (55 non-merge) and two recorded author identities, while the user reports one active developer. Section 15 targets Vercel/three EC2 API servers, while the protected workflow deploys frontend/backend artifacts to AWS. Resolve these external constraints before promising compliance; no pipeline or group history changes are authorized. |
| P0 | Continue the approved authentication/security contract through backend authorization, ownership, and clinical-data privacy. | PARTIALLY COMPLETED | Login/logout, V6 account-status mapping and login rejection, public CUSTOMER registration, opt-in first-ADMIN bootstrap, Next.js BFF cookies/CSRF, server role layouts, synthetic local registration/login, and revoked-token rejection have focused tests or local verification. The bootstrap was not run. Per-request JWT status/role refresh, healthcare ownership/privacy enforcement, WebSocket hand-off, production secret/runtime configuration, and other environments remain unverified or incomplete. |
| P0 | Integrate V6 account status into the existing user model and authentication. | COMPLETED — STAGE 2A | `User` maps `account_status` as a string enum and omits the legacy `active` mapping; the V6 trigger maintains compatibility. Existing CUSTOMER and first-ADMIN creation explicitly set ACTIVE; login rejects pending/deactivated accounts. Focused unit/MVC tests passed 90 cases. V6 application state remains unverified; JWT filter status/role refresh is a separate task. |
| P0 | Establish the Stage 2B cryptographic foundation for staff activation, display names, and rate-limit scopes. | COMPLETED — STAGE 2B | Added independent versioned HMAC/AES-GCM services, startup key-ring and key-separation validation, local secret-file loading, and focused tests (16 passed). Standalone only: no activation lifecycle, staff account creation, persistence, limiter operations, audit, or JWT-filter integration. No database/service access. |
| P0 | Establish protected backend authentication, role authorization, resource ownership, and clinical-data privacy. | NOT STARTED | Depends on P0 design. Test anonymous, wrong-role, wrong-owner, and MANAGER/ADMIN clinical-data denial before adding sensitive APIs. |
| P0 | Reconcile role/session/appointment schema semantics with the selected assignment and reviewed source SQL. | PARTIALLY COMPLETED | Documentation records that PHYSICAL requires a room, ONLINE may have `room_id` NULL, BR-04 active statuses are BOOKED/ARRIVED/IN_CONSULTATION, and BR-08 has no CONFIRMED state. Still resolve legacy role mapping, payment cardinality, retention-safe deletion, and data impact. No schema or migration change is approved. |
| P1 | Implement encryption, HMAC lookup, password hashing, and safe secret configuration. | PARTIALLY COMPLETED | Email HMAC, BCrypt, transactional user creation, public CUSTOMER registration, BR-10 password complexity validation, and standalone versioned staff activation/display-name/rate-limit crypto foundations have focused tests. Database-backed persistence and staff-flow integration are unverified/not implemented. NIC/phone validation, NIC HMAC, other approved field integrations, operational key rotation/custody, and remaining secret remediation are outstanding. |
| P1 | Build a vertical slice for doctors/sessions and concurrency-safe appointment booking/cancellation. | NOT STARTED | Depends on schema and security decisions. Cover all BR-01..BR-11 bounds, cutoffs, ownership, number non-reuse/capacity, concurrent final-slot requests, transitions, and Asia/Colombo behavior. |
| P1 | Connect customer, doctor, manager, and admin healthcare workflows to approved APIs. | NOT STARTED | Authentication and CRUD flows exist, but route shells and the CRUD demo are not healthcare workflows. Do not invent endpoints; first approve their contracts, then add field validation, loading/error/empty states, responsive flows, and server-enforced access. |
| P1 | Implement secured STOMP queue, availability, private chat, and notifications. | NOT STARTED | Depends on identity, appointment/session behavior, and approved event/token contracts. Test each subscription/message, participant boundaries, 1000/1001-character payloads, and reconnect. |
| P1 | Reconcile the user-supplied schema-only dump with V1/V2 and `database/schema.sql`; record remaining evidence boundaries. | COMPLETED | The report documents the structural match and evidence limits. Separate read-only queries verified V1–V5 and zero users on local `medichannel_dev`; current contents of other tables and other environments remain unverified. |
| P1 | Verify assignment-target deployment and demo paths without replacing the protected workflow. | PARTIALLY COMPLETED | Source support and mocked tests for the explicitly gated temporary HTTP demonstration and configured public-origin validation are implemented. Production `MEDICHANNEL_PUBLIC_ORIGIN`/backend environment injection, systemd environment injection, and Nginx `/api/` routing remain unconfigured/unverified; assignment-compliant HTTPS/WSS deployment remains blocked. |
| P1 | Create and execute the assignment test/evidence matrix, then prepare report, role guides, slides, recording, and presentation. | NOT STARTED | At least 30 documented cases; report setup/action/expected/actual/result and distinguish automated, manual, blocked, and not-run cases. Submission artifacts are not verified in the repository. |

## Dependency order

1. Preserve the approved contract gates: actual local account count and V1–V5 Flyway/schema were verified read-only; do not infer role mappings or apply more migrations. The one-time ADMIN bootstrap is implemented but must be configured and operated using the documented single-run procedure. Verify WebSocket wording and routing compatibility before finalizing that handshake.
2. Implement and verify backend authorization/privacy and persistence/security foundations.
3. Implement a secure doctor/session/booking vertical slice and test business-rule boundaries and concurrency.
4. Connect frontend workflows, then implement secured realtime features.
5. Verify the approved assignment-target deployment and run end-to-end demonstrations.
6. Complete the 30-case test evidence and external submission deliverables.

Do not proceed to a dependent task while its prerequisite is blocked. Do not claim a route, table, dependency, generated page, or unrun test as completed functionality.

## Test evidence checklist

The assignment requires at least 30 documented cases. The matrix in [requirements-traceability.md](./requirements-traceability.md) identifies suggested acceptance tests for authentication/privacy, BR-01..BR-11, encryption, RT-01..RT-04, frontend, database, and deployment. These are recommendations only; no such feature suite was found or run in this audit.

Record case ID, setup, action, expected result, actual result, execution method, and pass/fail/blocked/not-run. Include boundary and concurrency cases. Build, lint, type-check, and health checks do not substitute for feature acceptance tests.

## Release controls

- Never edit an existing Flyway migration as a shortcut. Explain compatibility, data impact, rollout, and recovery; obtain human approval before migration execution or destructive database operations.
- The approved BR-01/04/08 interpretations are documentation/design decisions only; they do not authorize V3, a schema change, or implementation.
- Preserve existing CI/CD, automatic deployment, hosting, infrastructure, and branch workflow. Any proposed deployment change needs prior necessity, impact, risk, and rollback analysis plus explicit approval.
- Do not publish live URLs or claim HTTPS/WSS, routing, database connectivity, or a successful deployment without direct verification.
- The assignment says not to change the live system or repository after 5 December 2026 until results are released.
