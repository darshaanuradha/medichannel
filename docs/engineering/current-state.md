# MediChannel Current State

## Scope

This status is based on repository source and CI configuration reviewed on 2026-11-27. It separates application behavior from database design, UI scaffolding, and documentation claims. No live production behavior was independently tested.

## Implemented functionality

### Backend

- `GET /api/v1/health` returns a backend health response.
- `GET /api/v1/db-health` performs a simple database query and reports connectivity.
- CRUD-test endpoints create, list, read, update, and delete `crud_test_records`.
- The CRUD request DTO validates the name and description lengths.
- The CRUD service uses Spring Data JPA and transactional methods.
- A global exception handler returns JSON for validation errors and runtime exceptions.
- Flyway is enabled; V1 and V2 migration files are present.
- JPA is configured to validate mapped entities.

### Frontend

- A public landing page and route/layout groups exist for authentication, patients, doctors, staff, and administrators.
- Shared navigation and dashboard components are present.
- The CRUD-test page calls the backend for CRUD operations and displays loading, errors, and success states.
- A shared fetch helper supplies JSON GET, POST, PUT, and DELETE requests.

### Build and deployment workflow

GitHub Actions is configured to run backend Maven verification with PostgreSQL, frontend TypeScript checking, linting, and a Next.js production build. On qualifying main-branch pushes, it packages and deploys frontend and backend artifacts and performs health checks. This describes configured steps, not a recent successful run.

## Incomplete functionality

| Capability | Current evidence and status |
|---|---|
| Login and registration | Pages render forms, but buttons are not wired to submit requests. No backend authentication endpoints or implementation were found. |
| Authentication | No user authentication provider, credential verification service, token/session handling, or equivalent flow was found. |
| Authorization | Spring Security permits all requests. No backend role or ownership checks were found. Role-specific frontend routes are not a security boundary. |
| Appointment management | Database tables are present, but no appointment Java entity, repository, service, controller, or API was found. |
| Doctors, sessions, rooms, and patients | Database design and frontend routes exist, but no corresponding backend domain implementation was found. |
| Consultations and medical records | Schema design exists; application APIs and persistence behavior were not found. |
| Payments, feedback, notices, reports, and audit logs | Schema and documentation describe these concepts; corresponding backend features were not found. |
| Chat, live queues, and notifications | A WebSocket dependency and documented designs exist, but no broker setup, message handlers, or working client flow was found. |
| Dashboard data | Dashboard routes/cards exist, but displayed values are static rather than fetched from backend services. |
| Route-level access protection | No authenticated-user route guard was found in the frontend. |
| Production API routing | CI expects `/api/v1` on the frontend host, but the routing/proxy configuration is not present in the reviewed source. |
| Domain encryption | Schema columns are named for ciphertext/hash values, but matching application encryption/hash logic was not found. |

## Verified technical capabilities

These are supported by source or workflow configuration; they do not imply that a production deployment was exercised during this review.

- Spring MVC exposes the two health routes and five CRUD routes listed in [architecture.md](./architecture.md#frontend-backend-communication).
- The CRUD feature is represented across frontend, controller, service, repository, DTO, entity, and migration layers.
- Flyway migration files define the CRUD table and MediChannel domain schema.
- The standalone SQL schema and V2 migration list the same 14 domain tables and 11 explicit indexes.
- CI is configured to run a backend Maven verification, frontend type check, lint, and production build.
- CI builds a Next.js standalone output and backend JAR, and has deployment and health-check steps for those two application tiers.

## Important qualification

The README describes the intended healthcare platform and AWS topology. Planned features, database tables, route names, and dependencies are not evidence that the corresponding application workflows are implemented or that the live environment currently matches the documentation.