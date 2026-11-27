# MediChannel Implementation Roadmap

## Planning basis

The populated [assignment specification](../assignment/assignment-specification.md) is the user-selected requirements authority for this audit. The user selected its Section 15 free-service deployment target over its conflicting DEP-002 row and the original DOCX; see the [decision log](./decision-log.md). The assignment deadline is **5 December 2026**. Do not invent completion dates or represent proposed work as completed.

The repository currently has health checks and a CRUD demonstration; most healthcare workflows are absent. A user-supplied schema-only dump has been structurally reconciled with V1/V2 and `database/schema.sql`; the user also supplied local query outputs reporting successful V1/V2 history and zero users at query time. Copilot did not connect to PostgreSQL. The dump does not establish row data in other tables or other environments, and deployment state remains unverified. Preserve the existing CI/CD workflow and hosting configuration unless the user explicitly approves a change.

## Ordered work

| Priority | Work item | Status | Dependencies and exit evidence |
|---|---|---|---|
| P0 | Approve the authentication/security contract: identity/token issuer and validation, Next.js cookie boundary, REST forwarding, logout, STOMP hand-off, and assignment-role mapping. | PARTIALLY COMPLETED | Architecture is approved with conditions in [authentication-security-contract.md](./authentication-security-contract.md). User-supplied local outputs report V1/V2 success and zero users at query time; Copilot did not independently connect. This evidence does not approve any role mapping/migration. Finalize secure one-time bootstrap details; verify assignment wording and routing before treating WebSocket handshake as final. Authentication implementation remains NOT STARTED and needs separate authorization. |
| P0 | Establish protected backend authentication, role authorization, resource ownership, and clinical-data privacy. | NOT STARTED | Depends on P0 design. Test anonymous, wrong-role, wrong-owner, and MANAGER/ADMIN clinical-data denial before adding sensitive APIs. |
| P0 | Reconcile role/session/appointment schema semantics with the selected assignment and reviewed source SQL. | PARTIALLY COMPLETED | Documentation records that PHYSICAL requires a room, ONLINE may have `room_id` NULL, BR-04 active statuses are BOOKED/ARRIVED/IN_CONSULTATION, and BR-08 has no CONFIRMED state. Still resolve legacy role mapping, payment cardinality, retention-safe deletion, and data impact. No schema or migration change is approved. |
| P1 | Implement encryption, HMAC lookup, password hashing, and safe secret configuration. | NOT STARTED | Key custody and field format must be approved. Include randomized-IV, tamper, lookup, password-hash, logging, and secret-handling tests. |
| P1 | Build a vertical slice for doctors/sessions and concurrency-safe appointment booking/cancellation. | NOT STARTED | Depends on schema and security decisions. Cover all BR-01..BR-11 bounds, cutoffs, ownership, number non-reuse/capacity, concurrent final-slot requests, transitions, and Asia/Colombo behavior. |
| P1 | Connect customer, doctor, manager, and admin frontend workflows to verified APIs. | NOT STARTED | Current route shells and CRUD demo are not domain workflows. Add field validation, loading/error/empty states, responsive flows, and server-enforced access. |
| P1 | Implement secured STOMP queue, availability, private chat, and notifications. | NOT STARTED | Depends on identity, appointment/session behavior, and approved event/token contracts. Test each subscription/message, participant boundaries, 1000/1001-character payloads, and reconnect. |
| P1 | Reconcile the user-supplied schema-only dump with V1/V2 and `database/schema.sql`; record remaining evidence boundaries. | COMPLETED | The report documents the structural match and evidence limits. User-supplied outputs report successful V1/V2 history and no users at query time. Copilot did not connect or execute SQL; current rows in other tables and other environments remain unverified. |
| P1 | Verify assignment-target deployment and demo paths without replacing the protected workflow. | BLOCKED | Selected assignment target specifies free services: PostgreSQL on Neon/Supabase, API/WebSockets on three AWS EC2 servers, frontend on Vercel. Confirm deployment ownership, routing, HTTPS/WSS, CORS, and rollback with the maintainer before any change. |
| P1 | Create and execute the assignment test/evidence matrix, then prepare report, role guides, slides, recording, and presentation. | NOT STARTED | At least 30 documented cases; report setup/action/expected/actual/result and distinguish automated, manual, blocked, and not-run cases. Submission artifacts are not verified in the repository. |

## Dependency order

1. Preserve the approved contract gates: inspect actual account rows and Flyway history before any role mapping/migration; finalize secure one-time ADMIN bootstrap details; verify WebSocket wording and routing compatibility. User-supplied local outputs report successful V1/V2 history and zero users at query time, but do not authorize mapping or migration and do not establish other environments.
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
