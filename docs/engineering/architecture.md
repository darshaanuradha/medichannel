# MediChannel Architecture

## Authority, scope, and evidence

The populated `docs/assignment/assignment-specification.md` is the requirements source selected by the user for this audit. For deployment, the user selected Section 15 (three AWS EC2 API servers) over the conflicting DEP-002 row in the same Markdown file and the original [DOCX brief](../IT404050%20Assignment%202%20-%20MediChannel%20Brief.docx); both alternatives name Render/Railway. Preserve this conflict and decision in the [decision log](./decision-log.md); the requirements matrix is in [requirements-traceability.md](./requirements-traceability.md).

This document distinguishes:

- **Current implementation**: behavior verified in application source.
- **Assignment target**: architecture required by the authorized university brief, not necessarily implemented.
- **Unverified**: runtime, hosting, or integration behavior not established from checked-in source.

Do not treat UI routes, database tables, README claims, or library dependencies as working functionality.

## Assignment target: system architecture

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
    Browser -->|login form| Route
    Route -. "authentication API / token exchange contract TBD" .-> API
    Route -->|"Set-Cookie: signed expiring JWT; HttpOnly; Secure"| Browser
    Browser -. "REST cookie forwarding / routing contract TBD" .-> API
    Browser -. "authenticated STOMP token; wss in production" .-> STOMP
    API --> DB
    STOMP --> DB
```

The brief requires an expiring signed JWT stored in an HTTP-only, Secure cookie set by a Next.js route handler running on Node.js. It also requires the first ADMIN to be created at startup from environment-supplied values. The brief does not define whether Spring Boot or the route handler issues/signs the token, how REST requests forward/validate it, or exactly how the login token reaches STOMP. Those boundaries need an explicit design; this document does not invent an endpoint or token-transfer mechanism.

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

The current frontend and database use patient/staff labels and the database role check contains admin/patient/doctor/staff. This conflicts with CUSTOMER/MANAGER and must be reconciled with the assignment authority before changing application roles or migrations.

## Component responsibilities

### Next.js frontend

**Assignment target:** App Router areas for public, customer, doctor, manager, and admin experiences; reusable components; bound forms with field errors; loading/error/empty states; responsive layouts; one shared API helper; and route protection for user experience. A Node.js route handler sets the authentication cookie.

**Current implementation:** Role-named routes and shared UI exist, but patient/staff route names differ from the assignment. Login/register forms are not wired to API calls, several pages are placeholders, and dashboard data is static. `frontend/lib/api.ts` is used by the CRUD demonstration only.

### Spring Boot API

**Assignment target:** Layered controller/service/repository/entity/DTO architecture; Bean Validation; consistent JSON errors and correct HTTP status codes; pagination for long lists; secure REST and WebSocket behavior; and health endpoint.

**Current implementation:** Health and database-health controllers plus CRUD-test controller/service/repository/entity/DTO exist. Spring Security currently permits all requests; no assignment domain APIs or WebSocket message handlers were found.

### PostgreSQL

**Assignment target:** Relational constraints and indexes, seed data containing fictional users/appointments for each role/status, history preservation, and numeric monetary values.

**Current implementation:** V1 creates the CRUD-test table. V2 and `database/schema.sql` define 14 MediChannel domain tables and 11 explicit indexes. Only the CRUD-test table has a Java JPA entity. Schema presence does not implement domain APIs or business rules.

## Authentication and cookie architecture

The target login boundary is a Next.js route handler using the Node.js runtime. It sets an HTTP-only, Secure cookie containing a signed JWT with an expiry. Passwords are stored only as BCrypt hashes. The brief also specifies five failed-login attempts followed by a 15-minute lock and one general wrong-login error.

Implementation decisions still required include token issuance/validation ownership, the API contract between Next.js and Spring Boot, token forwarding to REST, logout/invalidation behavior, and token hand-off to STOMP. No such flow currently exists in the source.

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

The database contains fields named for ciphertext and HMACs, but no matching cryptographic implementation was found. The names alone are not evidence of encryption. The current tracked backend properties also contain a database-password fallback; its value is intentionally omitted. Remove/replace it only through an approved secure configuration change and handle any required rotation safely.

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

The exact concurrency mechanism is a design decision. It must guarantee BR-03 under simultaneous requests; a uniqueness constraint alone does not allocate numbers or prevent capacity races.

The required state models include session states SCHEDULED, OPEN, IN_PROGRESS, COMPLETED, CANCELLED and appointment states BOOKED, ARRIVED, IN_CONSULTATION, COMPLETED, NO_SHOW, with the physical/online transition difference in BR-08. Current migration values do not match these states. Resolve this mismatch before altering migrations.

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

- Current role constraint is admin/patient/doctor/staff; assignment roles are CUSTOMER/DOCTOR/MANAGER/ADMIN.
- Current `sessions.room_id` is NOT NULL, but the assignment says online sessions do not require a room.
- Current session state check omits OPEN.
- Current appointment state check omits ARRIVED and IN_CONSULTATION and includes CONFIRMED.
- Existing checks do not by themselves enforce the full capacity/duration ranges, overlap rules, booking cutoffs, per-customer active uniqueness, or race-safe number allocation.
- Some schema relationships use cascading deletion, while BR-11 requires preserving records with history.

Flyway is enabled at `classpath:db/migration`; JPA is set to validate mapped entities. Whether either migration ran in any particular environment is unverified. Do not edit committed migrations without a reviewed impact/rollout plan and explicit approval.

## Deployment architecture

**Selected assignment target:** per Section 15, free services in this order: PostgreSQL on Neon or Supabase; Spring Boot API and WebSockets on three AWS EC2 servers; Next.js frontend on Vercel, with CORS updated to the selected frontend URL. This differs from DEP-002 in the Markdown and the original DOCX API-hosting recommendation. Verify connectivity, TLS/WSS, routing, and the selected providers' limits before claiming a live deployment.

**Current repository:** GitHub Actions configures backend/frontend artifact deployment to AWS hosts on a successful push to `main`, and probes health. It does not provision PostgreSQL or deploy the frontend to Vercel. No live infrastructure, provider status, API routing, TLS, or runtime URL was independently verified.

Do not silently replace the existing deployment architecture. The existing CI/CD and hosting configuration are protected; any assignment-target change requires the user's explicit approval and a documented impact and rollback plan.
