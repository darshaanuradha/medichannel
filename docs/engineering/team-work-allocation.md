# MediChannel Five-Person Work Allocation

**Planning date:** 30 November 2026
**Team model:** 1 Team Lead and 4 Developers
**Scope:** Remaining assignment work
**Status basis:** Repository evidence, not intended or unexecuted work

This allocation is a practical work partition. It does not claim that 60 meaningful commits are complete, that all five members have sufficient evidence, or that any feature is implemented.

## Team roles

| Role | Primary ownership | Required collaboration |
|---|---|---|
| Team Lead / Architect | Priorities, PR review, architecture decisions, traceability, report coordination | Coordinates every member and resolves cross-layer blockers |
| Developer 1 — Backend Auth and Security | Ownership, profile, account lifecycle, privacy, encryption integration | Frontend auth, database, QA, STOMP authorization |
| Developer 2 — Backend Booking and Sessions | Sessions, booking, BR-01-BR-11, payments, concurrency | Database, doctor/manager workflows, QA |
| Developer 3 — Frontend and UX | Role pages, forms, states, direct-route UX, API integration | Backend DTO contracts, security, QA |
| Developer 4 — Realtime, Data, CI Evidence | STOMP, notifications, report queries, test evidence, assignment artifacts | Backend, frontend, database, Team Lead |

The Team Lead should remain accountable for integration without becoming the sole implementer.

## Work packages

### Team Lead / Architect

1. Approve first vertical-slice contract and final API/DTO/error conventions.
2. Review all pull requests for assignment compliance and security.
3. Maintain requirements traceability and decision records.
4. Coordinate schema migrations and obtain separate approval before execution.
5. Coordinate report structure, rubric mapping, slides, demo accounts, and final presentation.
6. Verify that no real patient or personal data is used.
7. Confirm branch and PR policy with the course maintainer.

Exit evidence:

- Approved architecture/API contract
- Reviewed PR history
- Synchronized traceability and progress
- Report/presentation planning status
- No secret or patient-data exposure

### Developer 1 — Backend Auth, Privacy, and Security

1. Add required CUSTOMER profile fields and server-side NIC/phone/profile validation.
2. Complete customer ownership checks for profiles and appointments.
3. Enforce MANAGER/ADMIN denial of consultation notes, prescriptions, reasons for visit, and chat.
4. Integrate AES-256-GCM/HMAC for the approved remaining personal fields.
5. Complete account lifecycle operations, temporary password/change-on-first-login, and audit logging.
6. Add anonymous/wrong-role/wrong-owner/clinical-privacy test cases.

Exit evidence:

- Rejected unauthorized/ownership violations
- Synthetic encrypted persistence and correct authorized reads
- Account lifecycle tests
- Audit events without medical payload data

### Developer 2 — Backend Booking, Sessions, and Data Integrity

1. Reconcile approved session/appointment semantics and propose reviewed migrations.
2. Implement doctor/session reference operations and conflict validation.
3. Implement race-safe number allocation, capacity, cutoffs, estimates, cancellation, and retention.
4. Implement manager reception, walk-in, payment, and state-transition services.
5. Implement session cancellation/delay effects and whole-session notifications.
6. Add PostgreSQL concurrency and timezone boundary tests.

Exit evidence:

- BR-01-BR-11 boundary/concurrency tests
- Approved migration evidence
- Retained history for cancelled records
- Owner and role authorization tests

### Developer 3 — Frontend and UX

1. Replace placeholder role pages with bound forms and server API calls.
2. Complete public search, customer profile/appointments, doctor work, staff reception, and admin account flows.
3. Preserve canonical role values while retaining current patient/staff route labels.
4. Add loading, error, empty, field-validation, confirmation, and responsive states.
5. Ensure direct-route access is usable but remains protected by backend authorization.
6. Add frontend route/component tests and browser evidence where tools permit.

Exit evidence:

- Connected assignment flows for all four roles
- Field/state coverage
- No static figures for live metrics
- Browser and unit evidence documented

### Developer 4 — Realtime, Reporting, and Assignment Evidence

1. Define and implement approved STOMP destinations, participant rules, and reconnect behavior.
2. Implement queue/availability/chat/notification events and persisted notification state.
3. Implement backend dashboard/report calculations and connect approved views.
4. Build and maintain the 30-case assignment test matrix.
5. Produce screenshots, test recordings, setup evidence, and presentation/demo notes.
6. Coordinate live deployment verification without changing the protected pipeline.

Exit evidence:

- RT-01-RT-04 authorization and reconnect tests
- Report calculation fixtures
- 30+ documented test cases
- Live demonstration evidence and report artifacts

## Recommended implementation sequence

1. Team Lead approves the security and one domain-slice contract.
2. Developer 1 adds ownership/privacy foundations.
3. Developer 2 implements a doctor/session/booking vertical slice.
4. Developer 3 connects that slice to the customer and doctor UI.
5. Developer 4 adds realtime events and notification/report integration.
6. Remaining manager/admin workflows are assigned into verified slices.
7. All members contribute to the test matrix and external presentation evidence.

Do not start dependent workflow work while its API contract, schema semantics, or security boundary is blocked.

## Suggested pull-request ownership

| PR area | Reviewer minimum | Owning developer |
|---|---|---|
| Backend auth/privacy/profile | Team Lead + Developer 2 | Developer 1 |
| Session/booking/database | Team Lead + Developer 1 | Developer 2 |
| Frontend role workflows | Team Lead + Developer 1 | Developer 3 |
| STOMP/report/test evidence | Team Lead + Developer 2 | Developer 4 |
| Roadmap/report/docs synchronization | Team Lead + all reviewers as needed | Team Lead |

Protected deployment and infrastructure work requires explicit maintainer approval and is not assigned to a developer without an impact/risk/rollback plan.

## Contribution and deadline controls

- Use meaningful commits and explain each commit's purpose.
- Keep pull requests small and reviewable.
- Preserve the existing branch/merge/CI/CD workflow.
- Do not manufacture commits or alter shared history.
- Do not claim assignment criteria pass until tests and runtime evidence exist.
- Before 5 December 2026, freeze the live system and repository once submission is complete and follow course instructions about post-deadline changes.
