# MediChannel Deadline-Focused Implementation Roadmap

## Planning basis and constraints

The requested `docs/assignment/assignment-specification.md` is empty. This plan uses the DOCX brief as authorized by the user. Deadline: **5 December 2026**; the assignment is worth 40% of the course assessment and late submissions lose 10%. The brief says groups contain 4-5 people; actual group capacity and availability are unverified.

As of 27 November, there are eight calendar days including the deadline. The repository currently implements health checks and a CRUD demo, not the assignment's core healthcare workflows. A full-featured, secure system plus free-host deployment, 30+ tests, report, and presentation in this interval is a substantial delivery risk. This plan is a critical-path recommendation, not a guarantee of completion. Confirm what can be demonstrated safely; never label unimplemented work as complete.

## Mark-weight prioritization

| Rank by dependency and marks | Criterion | Marks | Scheduling rationale |
|---|---|---:|---|
| 1 | B. Spring Boot API | 12 | Provides the service contract required by all functional work. |
| 1 | D. Encryption/security evidence | 12 | Sensitive data protection and key handling block clinical features. |
| 1 | F. WebSockets | 12 | Depends on identity, sessions, appointments, and secured event contracts. |
| 2 | A. Database | 10 | Must support domain features and safe concurrent booking. |
| 2 | C. Authentication/roles/ownership | 10 | Prerequisite for every protected function and the privacy demo. |
| 2 | E. Booking rules | 10 | Core product flow; depends on data model, API, and security. |
| 2 | G. Frontend | 10 | Needs real APIs for a meaningful live demonstration. |
| 3 | J. Testing/documentation | 8 | Evidence is a separate deliverable and catches integration failures. |
| 4 | I. Caching/performance/deployment | 6 | Hosting and routing are critical to the demo; caching follows stable public APIs. |
| 5 | H. Feedback/notices/reports | 5 | Secondary workflow after account, session, and appointment foundations. |
| 5 | K. Presentation/demo/questions | 5 | Must be prepared against the live system and explainable by every member. |

Marks are not a reason to bypass dependencies: authentication and data integrity must precede exposing protected data, and the WebSocket implementation depends on an appointment/session model.

## Proposed schedule

This schedule assumes active parallel work by the full 4-5 member group, existing access to course/provider accounts, rapid decisions, and daily integration. Confirm those assumptions immediately.

| Dates | Phase and work | Dependencies / marking | Acceptance gate and tests |
|---|---|---|---|
| **Nov 27** | Requirement freeze: review [requirements-traceability.md](./requirements-traceability.md); confirm role interpretation, JWT issuer/forwarding, schema conflicts, permitted free-host choice, team owners, and live demo scope. Inventory external deliverables. | No code prerequisites. Prevents divergent implementations. | Every unknown with security/schema/deployment impact has an owner and decision; no undocumented endpoint/field assumptions. |
| **Nov 27-28** | Integration foundations: agree API error/status/pagination conventions, schema changes, seed approach, secure config handling, and production path. Remove/contain tracked credential fallback via approved secret-safe process. Establish a runnable PostgreSQL test path and smoke deployment plan. | A10, B12, C10, D12, I6. | Schema/API decisions are reviewed; no secret values in Git; chosen host proves database/API/frontend connectivity. Keep current migrations unchanged unless separately approved. |
| **Nov 28-29** | Security and persistence foundation: implement assignment role model, authentication, password hash, JWT/cookie boundary, backend authorization/ownership, key configuration, encryption/HMAC, core entities and safe initial ADMIN process. Parallelize only after interfaces are agreed. | C10 + D12; A10; blockers for all protected work. | Tests reject anonymous/wrong-role/wrong-owner access; password hash and encrypted-field round trips pass; sensitive payload is not in logs; migration/schema compatibility reviewed. |
| **Nov 29-Dec 1** | Core REST and booking vertical slice: implement public doctor/session reads, session validation and overlap rules, customer booking/list/cancel, appointment numbering, estimates, status transitions, and frontend flow. | B12, A10, E10, G10. | BR-01..BR-08 acceptance tests pass, especially concurrent final-slot and never-reuse cases; frontend can complete one physical and one online booking with persisted results. |
| **Dec 1-3** | Realtime vertical slice: STOMP connection auth, subscription/message authorization, live queue/availability, private consultation chat, event notifications, reconnect behavior, WSS through selected host. | F12; depends on C/D and appointment/session slice. | RT-01..RT-04 and RT-SEC tests pass; two browsers show queue changes; only the correct customer/doctor can use chat; 1000/1001-character boundary tested. |
| **Dec 2-3** | Manager/admin/customer completion: reception/check-in/payments/walk-ins, notices/feedback, account management/audit, backend reports, profile, consultation summary and feedback. | H5, C10, B12, G10; depends on core data and security. | Acceptance tests cover role rules, lifecycle, no clinical-content access for MANAGER/ADMIN, and backend-calculated reports. Keep secondary scope explicit if incomplete. |
| **Dec 3-4** | Performance and deployment: public-list TTL/invalidation, personal no-store headers, compression, free-host deployment in DB -> API -> frontend order, CORS, TLS/WSS, health/routing verification. | I6; all release candidates. | Live frontend/API paths and WSS work from the actual origin; doctor/speciality cache invalidates after writes; private responses are not cached. |
| **Dec 4** | Test and evidence freeze: complete a >=30-case test table; run automated suites, integration and browser smoke tests; capture ciphertext/authorized display evidence; prepare report, role manuals and screenshots; rehearsal. | J8, K5; depends on deployable feature slices. | Report contains 30+ cases including permissions, booking, encryption, realtime; record actual results; each demo item rehearsed on live URLs. |
| **Dec 5** | Submit by deadline; live-demo/presentation readiness; preserve repository and system state. | Deadline and late penalty. | Verify submission checklist, working links, role accounts in submission form only, slides/backup recording; do not make post-deadline changes until results are released. |

If a prerequisite or host is unavailable, report it as blocked/unverified and present the strongest working vertical slice rather than simulating success.

## Suggested parallel workstreams

These are role suggestions, not assignments to named students. Interface decisions and integration ownership must be agreed by the group.

1. **Identity/privacy:** authentication, authorization, ownership, password/encryption key handling, security tests.
2. **Data/API/booking:** schema review, seed data, doctor/session APIs, appointment rules and concurrency tests.
3. **Frontend:** functional public/customer/doctor/manager/admin routes, shared API client, field/state handling, responsive UX.
4. **Realtime/deployment:** STOMP security and events, free-host feasibility, routing/TLS/WSS smoke tests.
5. **Integration/evidence:** test matrix, report, screenshots, demo rehearsal and cross-member review. If the group has four members, combine this only after explicit ownership is agreed.

Every member must contribute meaningful work, be able to explain it, and participate in the presentation. Do not manufacture commits or claim authorship for another member.

## Minimum test evidence plan

The assignment requires at least 30 test cases. The following is a suggested allocation, not an already-existing suite:

| Area | Suggested cases | Required coverage |
|---|---:|---|
| Authentication, role, ownership, privacy | 6 | Anonymous, wrong role/owner, account lock, clinical data denied to MANAGER/ADMIN, audit. |
| BR-01 to BR-11 booking/session rules | 11 | Bounds, overlaps, allocation race/reuse/capacity, active duplicate, cutoff, estimate, cancellation, status flow, validation/time/history. |
| Encryption and secret handling | 4 | AES-GCM round-trip/tamper/random IV, HMAC lookup/uniqueness, bcrypt, no sensitive log/error content. |
| STOMP RT-01 to RT-04 and security | 5 | Queue, availability, private chat/length, affected-user notification, auth/authorization/reconnect. |
| API/database/frontend/deployment | 4 | Status/error/pagination, migration/seed constraints, end-to-end physical/online flow, live route/TLS/WSS smoke. |
| **Minimum** | **30** | Record case ID, setup, action, expected result, actual result, and pass/fail. |

Automate cases where practical. Do not report a test as passing until it has actually run; include blocked/not-run cases in the report.

## Release and architecture gates

- Do not alter V1/V2 migrations in place. Explain compatibility, data impact, deployment order, and recovery before proposing a new migration; obtain approval before application.
- Resolve assignment role/status/room conflicts before implementing APIs that depend on those values.
- Do not advertise a feature as implemented until its acceptance criteria and relevant tests pass.
- Do not expose a live API containing protected data before backend authentication, ownership, and privacy tests pass.
- Do not silently replace the AWS workflow with free hosting. Verify and document a separate assignment-compliant deployment plan.
- Freeze application/repository changes after 5 December until results are released, as required by the assignment.
