# MediChannel Implementation Roadmap

## Planning assumptions

This is a proposed order based on the source audit and documented product intent. It is not evidence that any phase has started. The README and schema provide design input, but policy details—especially access rules, authentication approach, privacy, and deployment routing—must be confirmed before implementation.

Do not treat this roadmap as authorization to change application code or migrations. Review and approve scope, acceptance criteria, and design decisions before implementation.

## Phase 0 — Confirm runtime and integration boundaries

**Priority:** First; can proceed in parallel with domain design.

**Dependencies:** None.

**Work:**

- Confirm how the production frontend host routes `/api/v1` to the backend.
- Confirm TLS termination, backend/database network boundaries, and which host services are provisioned outside CI.
- Record the verified deployment path without recording credentials or secret values.
- Agree on the API error and versioning contract for upcoming features.

**Acceptance criteria:**

- The deployment path from browser to frontend, API, and database is documented with verified versus externally assumed components marked.
- A request to the deployed frontend host's API path is shown to reach the backend through the intended routing layer.
- Health checks verify the intended production protocol and route; no credentials appear in logs or documentation.

**Testing requirements:**

- A deployment smoke test checks frontend availability and backend health through the same route the browser will use.
- A database health check confirms backend-to-database connectivity.
- TLS behavior is verified at the public edge if HTTPS is part of the approved deployment design.

## Phase 1 — Establish identity and authorization

**Priority:** Critical prerequisite for protected features.

**Dependencies:** Phase 0 routing and runtime decisions; product confirmation of identity and access policy.

**Work:**

- Confirm the documented roles and account lifecycle against product requirements.
- Select and document an authentication/session approach; the current code does not establish one.
- Implement registration/login and the required account-management flows.
- Enforce authorization and resource ownership on the backend. Frontend route protection may supplement this but cannot replace it.
- Revisit CSRF, CORS, credential handling, and error responses for the selected design.

**Acceptance criteria:**

- Approved authentication flows work end to end and reject invalid credentials.
- Anonymous requests cannot invoke protected operations.
- Backend tests prove allowed and denied access for each approved role and ownership boundary.
- Frontend login and registration submit to real backend endpoints and show success/error states.
- No secret material or personal data is logged by the implemented flows.

**Testing requirements:**

- Unit and integration tests cover authentication outcomes, account status rules, and authorization decisions.
- API tests cover anonymous, authenticated, wrong-role, and wrong-owner cases.
- Browser tests cover the approved sign-in and sign-out journeys.

## Phase 2 — Implement scheduling and reference data

**Priority:** High; foundation for booking.

**Dependencies:** Phase 1 for staff/doctor access controls; approved domain/API contract.

**Work:**

- Implement domain persistence and APIs for specialisations, doctors, rooms, and sessions using the approved schema.
- Define which read operations are public and which changes require staff, doctor, or admin permissions.
- Connect corresponding frontend screens to these APIs.

**Acceptance criteria:**

- Approved users can create, view, update, and deactivate supported reference and scheduling data.
- Backend validation enforces the approved schedule, capacity, and time rules.
- Frontend views display backend data and report loading and error states rather than presenting static values as live data.

**Testing requirements:**

- Repository/service/API tests cover constraints and invalid scheduling inputs.
- Authorization tests cover public reads and restricted changes according to the approved policy.
- Frontend tests verify the key create/edit/list flows.

## Phase 3 — Implement patient and appointment workflows

**Priority:** High; core product capability.

**Dependencies:** Phases 1 and 2; approved booking, cancellation, and ownership rules.

**Work:**

- Implement patient profile persistence and endpoints.
- Implement appointment booking, retrieval, and cancellation.
- Use database constraints and transaction-safe service logic to preserve appointment-number uniqueness and capacity rules.
- Connect patient and staff appointment screens to the backend.

**Acceptance criteria:**

- A patient can perform only the approved operations on their own profile and appointments.
- Booking honors session capacity and cannot issue duplicate appointment numbers for a session.
- Cancellation behavior follows the approved business rules.
- Staff flows, if approved, are authorized and auditable according to the requirements.

**Testing requirements:**

- Integration tests cover booking success, full sessions, conflicting/concurrent booking attempts, cancellation, and ownership denial.
- Database tests verify uniqueness and relational constraints.
- Frontend tests cover booking, appointment list, cancellation, and error scenarios.

## Phase 4 — Implement consultations and real-time features

**Priority:** High, after appointment and identity foundations.

**Dependencies:** Phases 1 and 3; explicit privacy and consultation-access policy.

**Work:**

- Implement consultation persistence and the approved doctor/patient access model.
- Decide and implement the real-time protocol and event contract before relying on the existing WebSocket dependency.
- Implement queue updates, chat, and notifications only after message authentication, authorization, and data-handling rules are defined.

**Acceptance criteria:**

- Only authorized participants can access the consultation data and conversation for an appointment.
- Consultation records and real-time events follow the approved privacy and retention policy.
- Reconnection and duplicate/replayed event behavior is defined and tested where applicable.

**Testing requirements:**

- Backend tests cover consultation ownership and state transitions.
- Real-time integration tests cover authorized subscriptions/messages and denied access.
- Browser tests cover the approved doctor/patient consultation flow.

## Phase 5 — Complete operational and administrative workflows

**Priority:** After the relevant domain prerequisites.

**Dependencies:** Phase 1 and the domain data needed by each feature:

- Payments depend on appointments and an approved payment-recording policy.
- Feedback depends on appointments and an approved moderation policy.
- Notices depend on approved publishing permissions.
- Notifications depend on user identity and the events that trigger them.
- Reports depend on validated domain data and approved metric definitions.
- Audit logging depends on identity and a defined list of auditable actions.

**Acceptance criteria:**

- Each workflow has a documented role policy and backend enforcement.
- Reports are based on persisted domain data, not hard-coded dashboard values.
- Audit records are generated for approved actions without recording sensitive medical content.
- Notification delivery and read state match the approved product behavior.

**Testing requirements:**

- Service/API tests cover each workflow’s permissions, state changes, and validation rules.
- Reporting tests verify results against controlled fixtures.
- Notification and audit tests verify triggering and data minimization.
- Frontend tests cover the approved staff/admin workflows.

## Phase 6 — Release readiness and operational verification

**Priority:** Required before production use of newly implemented workflows.

**Dependencies:** Relevant feature phases complete; deployment routing and security decisions approved.

**Work:**

- Add end-to-end smoke coverage for implemented workflows.
- Verify production routing, TLS, service restart/rollback, and database migration procedure.
- Ensure deployment and operational documentation match the actual managed infrastructure.
- Review logs, error responses, and access controls for personal and medical data handling.

**Acceptance criteria:**

- A release candidate passes the agreed build, test, and smoke-test gates.
- Deployment can be reproduced from documented, reviewed configuration without publishing secrets.
- Rollback and migration recovery procedures are documented and exercised safely in a non-production environment.

**Testing requirements:**

- CI includes backend tests, frontend type/lint/build checks, and automated behavior tests for implemented features.
- Staging smoke tests exercise browser-to-API routing and required database interactions.
- Production verification confirms public routes and protected-route behavior without exposing credentials or sensitive data.