# MediChannel Architecture

## Authority, scope, and evidence

The populated `docs/assignment/assignment-specification.md` is the requirements source selected by the user for this audit. For deployment, the user selected Section 15 (three AWS EC2 API servers) over the conflicting DEP-002 row in the same Markdown file and the original [DOCX brief](../IT404050%20Assignment%202%20-%20MediChannel%20Brief.docx); both alternatives name Render/Railway. Preserve this conflict and decision in the [decision log](./decision-log.md); the requirements matrix is in [requirements-traceability.md](./requirements-traceability.md).

This document distinguishes:

- **Current implementation**: behavior verified in application source.
- **Assignment target**: architecture required by the authorized university brief, not necessarily implemented.
- **Unverified**: runtime, hosting, or integration behavior not established from checked-in source.

Do not treat UI routes, database tables, README claims, or library dependencies as working functionality.

## Assignment target and current HTTP boundary

The assignment requires a web application with a Next.js frontend, Spring Boot REST/WebSocket backend, and PostgreSQL database. The target should remain within that application stack.

```mermaid
flowchart LR
    Browser[Browser]
    Next[Next.js App Router]
    Route[Next.js Node.js route handler]
    API[Spring Boot REST API]
    STOMP[Spring Boot STOMP over WebSocket]
    DB[(PostgreSQL)]

    Browser --> Next
    Browser -->|"same-origin auth/CRUD requests"| Route
    Route -->|"login/register/me/logout and allowlisted CRUD; JWT forwarded server-side"| API
    API --> DB
    Route -->|"Set-Cookie: expiring JWT; HttpOnly; Secure by default"| Browser
    Browser -. "future authenticated STOMP; WSS in production" .-> STOMP
```

The approved implementation uses Spring Boot as the sole JWT issuer/validator and Next.js Node.js route handlers as the browser-facing BFF. The BFF stores the backend-issued token in the session cookie and forwards it server-to-server. Production cookies default to Secure; the separately approved temporary university HTTP demonstration uses non-Secure cookies only behind explicit flags and synthetic data. STOMP token hand-off remains provisional and no WebSocket endpoint is implemented.

The backend must be the authorization authority. It checks every REST operation and every WebSocket subscription/message. The frontend may protect routes for usability, but frontend checks are not a substitute for server enforcement.

## Four authenticated roles and public guest

The assignment identifies four account roles plus a public guest:

| Actor | Assignment responsibility |
|---|---|
| Guest | Search doctors/sessions, view live availability, read notices, register, and log in. |
| CUSTOMER | Manage own profile, book/cancel, view own appointments/queue, join own consultation, view own medical summary, and give feedback. |
| DOCTOR | Work with own sessions/patient lists, advance session status/queue, and conduct consultations for assigned appointments. |
| MANAGER | Manage reference data/sessions, reception, payments/walk-ins, notices/feedback, dashboard, and reports. Must not read clinical notes, prescriptions, reasons for visit, or chat messages. |
| ADMIN | Manage doctor/manager accounts, account state/password reset, and audit/system dashboard. Must not read the protected clinical content above. |

Frontend route groups retain the labels patient/staff but map them to canonical `CUSTOMER`/`MANAGER` roles in the shared auth contract and server-side layouts. V2 originally created a lowercase role constraint; V3 replaces it with the four canonical account roles. V1-V5 were verified on local `medichannel_dev` in the recorded read-only check, but other environments remain unverified. Do not infer role mappings for other databases.

## Component responsibilities

### Next.js frontend

**Assignment target:** App Router areas for public, customer, doctor, manager, and admin experiences; reusable components; bound forms with field errors; loading/error/empty states; responsive layouts; one shared API helper; and route protection for user experience. A Node.js route handler sets the authentication cookie.

**Current implementation:** Patient/staff route names differ from the assignment's CUSTOMER/MANAGER labels, but the auth contract maps canonical roles to these routes and server layouts enforce the session role for navigation. Login, registration, logout, session, CSRF, and allowlisted CRUD requests use same-origin Next.js Node.js handlers and the shared bounded BFF. Several healthcare pages are empty or placeholder content; dashboard values are static. The standalone frontend API helper is used by the CRUD demonstration.

### Spring Boot API

**Assignment target:** Layered controller/service/repository/entity/DTO architecture; Bean Validation; consistent JSON errors and correct HTTP status codes; pagination for long lists; secure REST and WebSocket behavior; and health endpoint.

**Current implementation:** Health, database-health, CRUD-test, authentication, ADMIN staff-account, and initial appointment controller/service layers exist. Public session discovery and CUSTOMER booking/history/cancellation APIs are implemented; DOCTOR queue/status APIs are scoped to the authenticated doctor's own sessions. Spring Security uses stateless JWT authentication, restricts these routes by role, and denies unmatched routes. Cancellation retains the appointment and number; an optional pending payment transaction is marked `cancelled` in the same transaction while `appointments.payment_status` remains `pending`. Doctor status transitions follow DEC-025. Queue responses expose patient ID, not encrypted full name or clinical data. Patient-name decryption, reception check-in, broader resource ownership/privacy, other healthcare workflows, and WebSocket message handlers remain incomplete. These routes require V7's schema contract, which was not applied or database-verified for this implementation.

### PostgreSQL

**Assignment target:** Relational constraints and indexes, seed data containing fictional users/appointments for each role/status, history preservation, and numeric monetary values.

**Current implementation:** V1 creates the CRUD-test table; V2 defines 14 MediChannel domain tables and 11 explicit indexes. V3-V6 add account/authentication-related schema changes. JPA maps the CRUD record, user, revoked-token, staff-activation-code, audit-log, patient, doctor, session, appointment, and payment entities; other domain tables remain unmapped. `database/schema.sql` remains aligned only with the V2 domain schema. V7 remains source-only and no database verification was performed for this booking stage. Schema presence does not implement domain APIs or business rules.

## Authentication and cookie architecture

The target login boundary is a Next.js route handler using the Node.js runtime. It sets an HTTP-only, Secure cookie containing a signed JWT with an expiry. Passwords are stored only as BCrypt hashes. The brief also specifies five failed-login attempts followed by a 15-minute lock and one general wrong-login error.

Implemented HTTP flow: Spring signs and validates the JWT; Next.js login calls the backend, confirms the current-user response, stores the token in an HTTP-only cookie, and forwards it in server-side Bearer requests. Logout revokes the current token and clears configured cookies; CSRF double-submit and Origin validation protect unsafe BFF requests. The origin is explicitly configured in production and is not derived from Host or forwarded headers. Remaining decisions concern WebSocket token hand-off and deployment/runtime configuration, not the existing HTTP authentication flow.

The backend must derive the authenticated principal from a verified token and enforce role and record ownership for each operation. In particular:

- CUSTOMER access is limited to that customer's own profile, appointments, consultation and permitted feedback.
- DOCTOR access to a consultation is limited to the treating doctor and assigned appointment.
- MANAGER and ADMIN must never receive consultation notes, prescriptions, reasons for visit, or chat messages.
- WebSocket connect authorization alone is insufficient; every subscription and message must also be authorized.

## Encryption and privacy architecture

The assignment requires:

- AES-256-GCM encryption with a random IV for each encrypted value, including email, full name, NIC, DOB, phone, address, visit reason, diagnosis, advice, prescription, and chat messages.
- HMAC-SHA256 lookup hashes in separate columns for email and NIC, supporting login, uniqueness, and search without using plaintext as the lookup key.
- BCrypt password hashes; passwords are not reversibly encrypted.
- Encryption keys, JWT secret, and database password supplied only through environment-based deployment secrets, never committed to GitHub.
- HTTPS for all application traffic and WSS for production real-time traffic.
- No personal data, tokens, or stack traces in logs/errors; validate inputs and render user text safely.

AES-256-GCM email encryption, email HMAC-SHA256 lookup, and BCrypt password hashing are implemented for the user-creation path and have focused tests. Persistence was also exercised with synthetic local registration. Encryption/HMAC for NIC, phone, address, DOB, consultation and chat fields is not implemented; schema names alone are not proof those values are protected. The tracked backend properties contain a database-password fallback; its value is intentionally omitted. Remediate and rotate it only through an approved secure configuration change.

Required evidence includes an unreadable ciphertext value in the database and the corresponding value correctly displayed to an authorized user in the application. Do not use real patient information for this evidence.

## Appointment and queue architecture

The assignment calls for controller -> service -> repository -> entity/DTO layers. The service layer owns booking rules and transactional state changes; database constraints provide an additional integrity boundary.

Target booking flow:

1. Validate actor, profile, session type, session state, and booking cutoff.
2. Validate physical room versus online session requirements.
3. Atomically allocate the next non-reused appointment number within capacity.
4. Enforce one active appointment per CUSTOMER/session.
5. Persist booking and booking reference transactionally.
6. Calculate estimated time as `start time + (number - 1) * minutes per patient + session delay`.
7. Publish the availability update only after the booking commits.

The booking service currently locks the session row and queries the maximum appointment number without a status filter. The doctor status and customer cancellation paths lock the appointment row; cancellation also locks an existing payment row. These source-level mechanisms have focused unit tests, but their behavior has not been verified against PostgreSQL. Future payment writers must acquire the appointment lock before changing/creating its transaction record to serialize against cancellation. A uniqueness constraint alone does not allocate numbers or prevent capacity races.

The required state models include session states SCHEDULED, OPEN, IN_PROGRESS, COMPLETED, CANCELLED and appointment states BOOKED, ARRIVED, IN_CONSULTATION, COMPLETED, NO_SHOW, with the physical/online transition difference in BR-08. Current migration values do not match these states. Resolve this mismatch before altering migrations.

The current doctor queue is paginated by session and scoped by the authenticated doctor's database profile. It returns appointment/session IDs, patient ID, appointment number, status, and session type only. No patient ciphertext is returned. The assignment expects the doctor to see the patient's name, but there is no patient-name decryption service or approved key contract; therefore name display is a documented gap. Reception-owned BOOKED-to-ARRIVED check-in is also outside the implemented doctor endpoint.

Cancellation uses `appointments.payment_status` as the eligibility authority. Per DEC-025, a pending appointment remains `pending`; an optional matching pending `payments` transaction is changed to `cancelled` in the same transaction. A mismatched transaction status aborts cancellation. V2 permits zero or one payment row per appointment and these statuses have different meanings; this is the approved application behavior, not equality between the two status columns.

## STOMP WebSocket architecture

Spring Boot WebSocket support with STOMP is the assignment target; production transport is WSS. Required events are:

- RT-01: current queue number to the relevant customers, doctor, and manager.
- RT-02: session availability after every booking/cancellation.
- RT-03: private doctor-customer consultation chat, typing and connection state, encrypted message persistence, maximum 1000 characters.
- RT-04: called, three-away, delayed, cancelled, and consultation-started notifications to affected users only.

Connection authentication uses the login token. Check permission for every subscription and message, restrict the consultation room to its customer and treating doctor, and reconnect after network loss. Event destination names, token forwarding details, and retry/idempotency rules are not specified and must be designed. No STOMP endpoint or client exists in the current implementation.

## Database design and conflicts

The current V2 migration and standalone schema list `users`, `patients`, `specialisations`, `doctors`, `rooms`, `sessions`, `appointments`, `consultations`, `chat_messages`, `payments`, `notifications`, `feedback`, `notices`, and `audit_logs`, with 11 explicit indexes. `payments` is needed by manager payment requirements but is omitted from the assignment's minimum-table list; it is present in the repository schema.

Known conflicts to resolve before migration changes:

- V2 initially used lowercase role values; V3 changes the check to canonical `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`. Local V1-V5 were verified, but other environments and account records are not established.
- Current `sessions.room_id` is NOT NULL, but the assignment says online sessions do not require a room.
- Current session state check omits OPEN.
- Current appointment state check omits ARRIVED and IN_CONSULTATION and includes CONFIRMED.
- Existing checks do not by themselves enforce the full capacity/duration ranges, overlap rules, booking cutoffs, per-customer active uniqueness, or race-safe number allocation.
- Some schema relationships use cascading deletion, while BR-11 requires preserving records with history.

Flyway is enabled at `classpath:db/migration`; JPA is set to validate mapped entities. V1-V5 were verified up to date on local `medichannel_dev` in the recorded read-only check, with no migration run during verification. Other environments remain unverified. Do not edit committed migrations without a reviewed impact/rollout plan and explicit approval.

## Deployment architecture

**Selected assignment target:** per Section 15, free services in this order: PostgreSQL on Neon or Supabase; Spring Boot API and WebSockets on three AWS EC2 servers; Next.js frontend on Vercel, with CORS updated to the selected frontend URL. This differs from DEP-002 in the Markdown and the original DOCX API-hosting recommendation. Verify connectivity, TLS/WSS, routing, and the selected providers' limits before claiming a live deployment.

**Current repository:** GitHub Actions configures backend/frontend artifact deployment to AWS hosts on a successful push to `main`, and probes health. It does not provision PostgreSQL or deploy the frontend to Vercel. No live infrastructure, provider status, API routing, TLS, or runtime URL was independently verified. The protected workflow still uses `develop`/`main` triggers while the checked-out branch is `dev`; no workflow change is authorized.

Do not silently replace the existing deployment architecture. The existing CI/CD and hosting configuration are protected; any assignment-target change requires the user's explicit approval and a documented impact and rollback plan.
