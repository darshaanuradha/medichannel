# MediChannel Current State Against the Assignment

## Source authority and review boundary

The requested `docs/assignment/assignment-specification.md` is empty (0 bytes). By explicit user authorization, this comparison uses the full brief in `docs/IT404050 Assignment 2 - MediChannel Brief.docx`. Reconcile again if the Markdown file is later populated.

The status labels apply to application behavior, not to the existence of UI, schema, documentation, or dependencies:

- **IMPLEMENTED**: behavior exists in application source.
- **PARTIAL**: some real implementation exists, but acceptance criteria are incomplete. UI-only shells are explicitly called out and do not count as working workflows.
- **MISSING**: no relevant working behavior was found.
- **UNVERIFIED**: requires live, group, or external submission evidence.

No live deployment was tested, no environment files were read, and no credentials are included.

## Implemented

### Backend

- `GET /api/v1/health` and `GET /api/v1/db-health` are implemented in `HealthController`.
- CRUD-test create/list/read/update/delete is implemented through `CrudTestController`, `CrudTestService`, `CrudTestRepository`, `CrudTestRecord`, and DTOs.
- CRUD request validation uses Jakarta Validation; service methods use transactions.
- Flyway is enabled, with V1 for `crud_test_records` and V2 for MediChannel domain tables/indexes. JPA validates mapped entities.
- The Spring Boot application uses the assignment's backend/database technologies.

### Frontend

- Next.js App Router and shared layout/navigation components exist.
- The CRUD-test page is connected to the shared API helper and supports loading, validation/error feedback, and create/read/update/delete.
- The frontend uses Next.js, React, TypeScript, and Tailwind CSS.

### Configured CI

- GitHub Actions configures Maven verification using a PostgreSQL service, TypeScript checking, ESLint, and a Next.js production build.
- The workflow packages and deploys backend/frontend artifacts to pre-existing hosts and runs health checks.
- These are configured steps, not evidence that a recent run or live deployment succeeded.

## Partial

| Area | Verified partial behavior | What remains |
|---|---|---|
| Authentication UI | Login and registration pages render forms. | Buttons do not submit; no auth endpoint, JWT, cookie, BCrypt, or lockout service. |
| Role pages | Patient, doctor, staff, and admin route/layout areas exist. | Assignment needs CUSTOMER and MANAGER; routes are not protected; several views are placeholders and dashboard values are static. |
| Patient/doctor/manager screens | Appointment, patient, profile, staff, and admin route shells exist. | No real appointment, profile, session, reception, or role-backed API operations. |
| REST foundations | CRUD controller/service/repository/DTO validation and health routes work in source. | No domain APIs, pagination, secure access controls, or demonstrated complete 401/403/409 contracts. |
| Database design | V2/schema define 14 domain tables and 11 explicit indexes. | Only CRUD entity is mapped; no fictional seed dataset; business logic/constraints are incomplete or conflict with rules. |
| Manager/admin dashboard/report surface | Dashboard pages/cards and admin report route exist. | Values are static/placeholders; no SQL/JPA report queries or account operations. |
| Deployment | AWS EC2 deployment steps exist in README/workflow. | Assignment requires free providers; actual live host state, TLS, and same-origin API routing are unverified. |

## Missing

- Public doctor/session search and notice browsing.
- Working CUSTOMER registration/login, account lockout, first-ADMIN bootstrap, user administration, and role/ownership enforcement.
- Patient-data encryption with AES-256-GCM and random per-value IV; HMAC-SHA256 computations for email/NIC; BCrypt password hashing.
- Doctor/specialisation/room/session CRUD and overlap checks.
- Appointment booking, safe number allocation, customer ownership, cancellation policy, time estimates, state progression, check-in, and walk-ins.
- Consultation access, summary/prescription, feedback submission/moderation, payment recording, notices, reports, audit logging, and notifications.
- STOMP broker/handlers/client, RT-01 through RT-04, WebSocket token authentication and per-message authorization.
- Public data TTL caching/invalidation, required response Cache-Control behavior, and response compression.
- Assignment test suite of at least 30 cases, report, live demonstration flows, and application evidence.

## Unverified

- Whether the documented AWS deployment or any frontend/API URL is currently live.
- Whether an external host-level proxy routes the frontend's relative `/api/v1` calls to the separately deployed backend.
- HTTPS/WSS behavior, production CORS, provider/database version, service configuration, and runtime availability.
- Group size, member contributions, the required 60 meaningful commits, role test accounts, and submission-form content.
- External report/slides/recording/peer-assessment submission and Week 16 schedule.
- Whether migrations have been applied to any particular database.

## Assignment conflicts found in code/schema

1. Assignment roles are CUSTOMER, DOCTOR, MANAGER, ADMIN; frontend route/navigation labels and database role constraint use patient, doctor, staff, admin.
2. Online sessions do not need a room per BR-01, but current schema requires `sessions.room_id`.
3. BR-01 includes OPEN; current session status constraint omits it.
4. BR-08 requires ARRIVED and IN_CONSULTATION; current appointment status constraint omits both and includes CONFIRMED.
5. BR-03 has a uniqueness constraint on `(session_id, appointment_number)`, but no Java allocation service to guarantee never-reused numbers, capacity, or simultaneous booking correctness.
6. The assignment requires payment recording but omits `payments` from its minimum table list; current schema includes a `payments` table.
7. README describes AWS deployment and PATIENT/STAFF roles, whereas the assignment specifies free hosting and CUSTOMER/MANAGER.
8. A tracked application property has a database password fallback, contrary to the assignment's environment-only secret requirement. Its value is intentionally not repeated here.

## Test status

The only backend test found is a Spring application context-load test. No frontend unit/browser test suite or feature-specific backend tests were found. CI build/type/lint steps are not substitutes for the assignment's 30+ scenario test table, which must include permission, booking, encryption, and real-time cases.

For requirement-level statuses, acceptance criteria, and suggested tests, see [requirements-traceability.md](./requirements-traceability.md).
