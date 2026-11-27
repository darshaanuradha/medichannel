# MediChannel System Architecture

## Scope and evidence labels

This document describes the architecture visible in the repository reviewed on 2026-11-27. It distinguishes source implementation from documentation and deployment assumptions.

- **Implemented** means there is application code for the capability.
- **Configured** means a build or deployment workflow is set up to perform it; it does not mean that workflow has recently passed.
- **Documented** means the README or database design describes it, but application code does not establish that it works.
- **Unverified** means the repository does not establish the behavior of the live environment.

No secrets, credentials, or environment-file contents are included here.

## System architecture

The project is organized as a three-tier application: a browser-facing Next.js application, a Spring Boot API, and PostgreSQL. The implemented end-to-end data flow is the CRUD demonstration.

```mermaid
flowchart LR
    Browser[User browser]
    Frontend[Next.js frontend]
    Backend[Spring Boot REST API]
    Database[(PostgreSQL)]

    Browser --> Frontend
    Browser -->|CRUD requests| Backend
    Backend -->|Spring Data JPA / JDBC| Database
```

In the production workflow, the frontend and backend are deployed separately. The frontend is built with a relative `/api/v1` API base, and the workflow probes that path on the frontend host. This implies that the frontend host must route API requests to the backend. The routing mechanism is **unverified**: no corresponding proxy or rewrite configuration was found in the application or workflow source.

The README documents a separate database host as part of the intended AWS deployment. The checked-in workflow deploys frontend and backend artifacts, but does not provision the database host. Live infrastructure and host-level configuration are outside what this source review can verify.

## Technology stack

| Area | Technologies and evidence |
|---|---|
| Frontend | Next.js 16.4.6 App Router, React 19.3.0, TypeScript 5, and Tailwind CSS 4.3.3, from `frontend/package.json`. |
| Backend | Java 25 and Spring Boot 4.1.2 with Spring MVC, Spring Data JPA, Flyway, Spring Security, validation, WebSocket, and Actuator dependencies, from `backend/pom.xml`. |
| Database | PostgreSQL. The README describes PostgreSQL 14+; CI uses a PostgreSQL 18 service. |
| Build and CI | Maven wrapper for the backend; npm scripts and GitHub Actions for frontend checks/builds and deployment packaging. |
| Deployment output | A runnable backend JAR and a Next.js standalone frontend package. |

Having a dependency does not establish a working feature. In particular, the WebSocket dependency is present, but no WebSocket broker configuration or message handlers were found.

## Component responsibilities

### Frontend

The Next.js App Router defines public, authentication, patient, doctor, staff, admin, and CRUD-demo pages under `frontend/app/`. Shared components provide dashboard layouts, navigation, headers, footers, statistic cards, and page headers.

The role-specific page groups are organizational UI structure, not an access-control boundary. Several pages use a shared under-development page component; dashboard statistics are static rather than loaded from backend services.

`frontend/lib/api.ts` provides JSON fetch helpers for GET, POST, PUT, and DELETE. In current source, the CRUD demo is the feature using these helpers. The helper uses no-store caching and reports non-success responses as errors.

### Backend

The Spring Boot application currently contains:

- Health and database-health REST endpoints.
- A CRUD demonstration controller, service, repository, entity, and request/response DTOs.
- A global REST exception handler.
- Spring Security and CORS configuration.

The backend does not currently contain application implementations for MediChannel authentication, role enforcement, appointments, consultations, payments, chat, or notifications.

### Database

Flyway is enabled and configured to load `classpath:db/migration`. JPA schema handling is set to validate mapped entities rather than generate tables.

The database design includes 14 domain tables: `users`, `patients`, `specialisations`, `doctors`, `rooms`, `sessions`, `appointments`, `consultations`, `chat_messages`, `payments`, `notifications`, `feedback`, `notices`, and `audit_logs`. The standalone schema and Flyway V2 migration both list these tables and the same 11 explicit indexes.

Flyway V1 separately creates `crud_test_records`. The only Java JPA entity found is `CrudTestRecord`, which maps that table. The other tables are schema design, not proof of domain persistence or behavior in the application.

The database design uses fields named for ciphertext and deterministic lookup hashes. No corresponding encryption or hash implementation was found in the reviewed Java source. Column naming alone does not provide encryption.

## Frontend-backend communication

The implemented CRUD flow is:

1. A browser page invokes a helper from `frontend/lib/api.ts`.
2. The helper uses `fetch` to call the configured API base plus an endpoint.
3. Spring MVC receives the request at `/api/v1/crud-tests`.
4. The controller delegates to `CrudTestService`.
5. The service uses `CrudTestRepository`, backed by Spring Data JPA.
6. PostgreSQL stores or returns the CRUD-test record.

The health endpoints are under `/api/v1`. The CRUD routes are:

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/health` | Backend availability |
| GET | `/api/v1/db-health` | Database connectivity check |
| POST | `/api/v1/crud-tests` | Create a CRUD-test record |
| GET | `/api/v1/crud-tests` | List records |
| GET | `/api/v1/crud-tests/{id}` | Read one record |
| PUT | `/api/v1/crud-tests/{id}` | Update a record |
| DELETE | `/api/v1/crud-tests/{id}` | Delete a record |

No appointment or authentication API endpoints were found. There is no implemented WebSocket communication flow.

The backend CORS configuration allows the local frontend origin. Production API routing is expected to be same-origin by the CI build and smoke-check paths, but the routing configuration is not checked in; do not assume the deployed path works solely from those checks.

## Database migration inventory

| Migration or file | Content |
|---|---|
| `backend/src/main/resources/db/migration/V1__create_crud_test_records.sql` | CRUD-demo table. |
| `backend/src/main/resources/db/migration/V2__create_medichannel_schema.sql` | 14 domain tables and 11 explicit indexes. |
| `database/schema.sql` | Standalone domain schema with the same 14-table and 11-index inventory. |

The repository configures Flyway to apply migrations at application startup. Whether migrations have been applied to any particular database was not checked.

## Deployment architecture

The README documents separate frontend, backend, and PostgreSQL hosts. GitHub Actions builds frontend and backend artifacts and deploys frontend and backend separately over SSH. The workflow restarts pre-existing host services and checks health endpoints.

The workflow does not provision the database host, install a reverse proxy, or define the host service units. Those are deployment prerequisites or external configuration, not reproducible infrastructure in this repository. The README is evidence of intended topology, not verification of current production infrastructure.