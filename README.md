# MediChannel

MediChannel is a full-stack healthcare appointment channelling, clinic queue management, and private online consultation platform built with **Next.js (App Router + Node BFF)**, **Spring Boot (REST + STOMP WebSockets + SSE)**, and **PostgreSQL (Flyway V1–V10)**.

**Documentation:** [Windows developer onboarding](docs/team-onboarding.md) · [Local configuration and secrets](docs/local-development-secrets.md) · [Architecture](docs/engineering/architecture.md) · [Deployment overview](docs/deployment-overview.md) · [Assignment specification](docs/assignment/assignment-specification.md)

## Implemented platform capabilities

| Area | Implemented scope |
|---|---|
| **Public Discovery & Landing** | Doctor & specialisation directory with search/filter/sort, session detail inspection, real-time public slot availability via SSE (`/api/v1/public/availability/stream`), published hospital notices, and approved patient feedback. |
| **Customer / Patient Portal** | Self-registration, profile management, session discovery (filter by date, type, specialisation, doctor) with live slot updates, sequential booking (`BR-02`/`BR-03`), 3-hour unpaid cancellation (`BR-04`), live queue tracking (`nowServing`, `patientsAhead`, `Asia/Colombo` estimated times), private online consultation chat, printable consultation summaries & prescriptions, notifications bell, and post-consultation feedback. |
| **Doctor Portal** | Assigned clinic schedule (`Asia/Colombo` today view & paginated session history), live queue console (`Start session`, `Mark arrived`, `Call next patient`, `Complete`, `No-show`, `End session`), encrypted consultation notes & prescriptions with append-only revision history (`BR-07`), and real-time online consultation chat. |
| **Manager / Reception Portal** | Specialisation, consultation room, and doctor profile management; clinic session scheduling with doctor/room overlap checks (`BR-01`), delay handling with automatic slot recalculation (`BR-06`), and cancellation with refunds/notifications; front-desk reception queue (arrival check-in, cash/card payment recording, registered patient lookup, walk-in booking); operational reports (daily revenue, doctor load, operational summary); notice publishing; and feedback moderation. |
| **Administrator Portal** | Staff onboarding via one-time activation codes, full account directory (`activate`, `deactivate`, `unlock`, `reset-password`), append-only audit log viewer with action/actor/target/date filters (`FR-021`), and 24-hour system overview metrics. |
| **Security & Privacy** | RS256 stateless JWT in HttpOnly cookies via Next.js BFF, CSRF double-submit & Origin/Fetch-Metadata checks, token revocation (`revoked_tokens`), brute-force lockout, separated AES-256-GCM encryption keys for PII (`email`, patient records, display names) vs. clinical data (visit reason, diagnosis, advice, prescription, chat messages), HMAC-SHA256 blind indexes (`email_hmac`, `nic_hmac`), and strict role/ownership enforcement. |
| **Real-Time Transport** | Authenticated STOMP over WebSocket (`/ws`) using short-lived WS-only JWTs (`/api/v1/auth/ws-token`) for session availability, live queue updates, private consultation chat, and personal notifications, plus unauthenticated SSE for public landing slot updates. |

## Architecture and technology stack

```mermaid
flowchart LR
    Browser[Browser]
    Next[Next.js 16 App Router + BFF]
    Spring[Spring Boot 4 REST + STOMP + SSE]
    DB[(PostgreSQL 18 / Flyway V1-V10)]
    Browser -->|"Same-origin /api/v1 (HttpOnly Cookie + CSRF)"| Next
    Next -->|"Validated server-side proxy"| Spring
    Browser -->|"STOMP /ws (WS-only JWT) & Public SSE"| Spring
    Spring --> DB
```

| Component | Version |
|---|---|
| Next.js | 16.4.6 |
| React | 19.3.0 |
| TypeScript | 5.x |
| Tailwind CSS | 4.3.3 |
| Spring Boot | 4.1.2 |
| Java | 25 |
| Maven | Wrapper (`backend/mvnw.cmd` / `backend/mvnw`) |
| Node.js | 24 |
| PostgreSQL | 16+ / 18 (Flyway migrations `V1`–`V10`, synchronized with `database/schema.sql`) |

## Repository map

```text
backend/                         Spring Boot REST/STOMP/SSE API, Flyway V1-V10 migrations, JUnit/MockMvc/integration tests
backend/run-local.ps1            Local Windows launcher; loads backend/.env and local cryptographic keys
database/schema.sql              Consolidated PostgreSQL schema synchronized with Flyway V1-V10
frontend/app/                    Next.js App Router portals: (public), (auth), (patient), (doctor), (staff), (admin), /api/v1 BFF
frontend/components/             Shared editorial Swiss healthcare UI components
frontend/lib/                    API contracts, BFF security helpers, real-time STOMP/SSE client
frontend/tests/                  Vitest unit, contract, security, and UI rendering test suites
docs/                            Assignment specification, onboarding, local secrets, architecture, and deployment guides
.github/workflows/ci.yml         CI verification and deployment workflow
```

## Local development & configuration

1. Follow the [Windows developer onboarding guide](docs/team-onboarding.md) and [Local development secrets](docs/local-development-secrets.md) to configure PostgreSQL (`medichannel_dev`) and generate local cryptographic keys.
2. Copy [backend/.env.example](backend/.env.example) to `backend/.env` and [frontend/.env.example](frontend/.env.example) to `frontend/.env.local`.
3. Start the backend from `backend/` using `.\run-local.ps1` (loads `backend/.env` and local dev keys, runs Flyway migrations `V1`–`V10`).
4. Start the frontend from `frontend/` using `npm install` and `npm run dev`.

## Verification commands

### Frontend (from `frontend/`)

```powershell
npm run lint
npx tsc --noEmit
npm test
npm run build
```

For production HTTPS builds, supply:

```powershell
$env:MEDICHANNEL_BACKEND_URL="https://api.medichannel.example/api/v1"
$env:MEDICHANNEL_PUBLIC_ORIGIN="https://medichannel.example"
$env:AUTH_COOKIE_SECURE="true"
$env:MEDICHANNEL_DEMO_HTTP="false"
npm run build
```

### Backend (from `backend/`)

Full verification (with PostgreSQL running):

```powershell
.\mvnw.cmd clean verify
```

DB-free unit & MockMvc test suite:

```powershell
.\mvnw.cmd clean test "-Dtest=!BackendApplicationTests,!RateLimitPostgresIntegrationTest,!StaffActivationPostgresIntegrationTest,!StaffActivationPostgresMigrationTest,!DoctorConsultationServiceTest,!DoctorDemoFixtureTest,!DoctorQueueConcurrencyTest,!DoctorQueueServiceTest,!DoctorScheduleServiceTest"
```

## API overview (`/api/v1`)

| Domain | Endpoints |
|---|---|
| Health & Auth | `GET /health`, `GET /db-health`, `POST /auth/register`, `POST /auth/login`, `GET /auth/me`, `POST /auth/logout`, `POST /auth/ws-token`, `POST /auth/activate-staff`, `POST /auth/first-login-password` |
| Public Discovery | `GET /public/specialisations`, `GET /public/doctors`, `GET /public/sessions/{id}`, `GET /public/notices`, `GET /public/feedback`, `GET /public/availability/stream` |
| Customer / Patient | `GET/PUT /customers/me/profile`, `GET /customers/me/dashboard`, `GET /sessions`, `POST /appointments`, `GET /appointments/me`, `POST /appointments/{id}/cancel`, `GET /appointments/{id}/consultation`, `GET/POST /appointments/{id}/messages`, `GET/POST /appointments/{id}/feedback` |
| Notifications | `GET /notifications`, `GET /notifications/unread-count`, `POST /notifications/{id}/read`, `POST /notifications/read-all` |
| Doctor | `GET /doctor/sessions`, `GET /doctor/sessions/{id}/appointments`, `POST /doctor/sessions/{id}/start\|call-next\|end`, `POST /doctor/sessions/{id}/appointments/{id}/arrive\|complete\|no-show`, `GET/PUT /doctor/sessions/{id}/appointments/{id}/consultation`, `GET .../consultation/history`, `GET/POST .../messages` |
| Manager / Reception | CRUD + status for `/manager/specialisations`, `/manager/rooms`, `/manager/doctors`, `/manager/sessions` (+ `delay`, `cancel`), `/manager/appointments` (`patients`, `walk-in`, `arrive`, `payment`), `/manager/reports/daily-revenue\|doctor-load\|operational-summary`, `/manager/notices`, `/manager/feedback` |
| Admin | `/admin/staff-accounts` (+ `activation-code`), `/admin/accounts` (+ `activate`, `deactivate`, `unlock`, `reset-password`), `GET /admin/audit-events`, `GET /admin/system-overview` |
