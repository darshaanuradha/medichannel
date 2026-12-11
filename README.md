# MediChannel

**MediChannel** is a full-stack hospital appointment channelling, real-time clinic queue management, and private online consultation platform built with **Next.js 16 (App Router + Server-Side BFF)**, **Spring Boot 4 (REST + STOMP WebSockets + SSE)**, and **PostgreSQL 18 (Flyway V1–V10)**.

[![GitHub Repository](https://img.shields.io/badge/GitHub-darshaanuradha%2Fmedichannel-16325c?logo=github)](https://github.com/darshaanuradha/medichannel)
[![Live Demo](https://img.shields.io/badge/Live%20Demo-18.140.113.216-166d5b?logo=amazonaws)](http://18.140.113.216/)
[![Java](https://img.shields.io/badge/Java-25-c26a2d?logo=openjdk)](backend/pom.xml)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-6db33f?logo=springboot)](backend/pom.xml)
[![Next.js](https://img.shields.io/badge/Next.js-16.4.6-000000?logo=nextdotjs)](frontend/package.json)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18%20%7C%20Flyway%20V1--V10-336791?logo=postgresql)](database/schema.sql)

---

## Live URLs & Links

| Resource | URL | Notes |
| --- | --- | --- |
| **GitHub Repository** | https://github.com/darshaanuradha/medichannel | Source code, Flyway migrations, tests, and CI workflows |
| **Live Web Application (Demo)** | http://18.140.113.216/ | Public doctor discovery, patient, doctor, staff/manager, and admin portals |
| **Live Login Portal** | http://18.140.113.216/login | Role-based sign-in (`CUSTOMER`, `DOCTOR`, `MANAGER`, `ADMIN`) |
| **Live Patient Registration** | http://18.140.113.216/register | Self-service patient (`CUSTOMER`) account registration |
| **Local Frontend (Dev)** | `http://localhost:3000` | Next.js App Router + same-origin `/api/v1` BFF |
| **Local Backend API (Dev)** | `http://localhost:8080/api/v1` | Spring Boot REST API (`GET /health`, `GET /db-health`) |
| **Local Real-Time WebSocket (Dev)** | `ws://localhost:8080/ws` | Authenticated STOMP over WebSocket endpoint |

> **Demo Environment Notice:** The live demonstration instance at `http://18.140.113.216/` runs in temporary HTTP demo mode for university evaluation. Use synthetic test accounts and sample data only — never submit real patient personal or medical data over HTTP. Production deployments require HTTPS with `AUTH_COOKIE_SECURE=true` and `MEDICHANNEL_DEMO_HTTP=false`.

---

## Table of Contents

- [Platform Capabilities](#platform-capabilities)
- [Architecture & Technology Stack](#architecture--technology-stack)
- [Repository Structure](#repository-structure)
- [How to Run Locally](#how-to-run-locally)
- [Environment Variables Reference](#environment-variables-reference)
- [Database Migrations & Automatic Dev Seeding](#database-migrations--automatic-dev-seeding)
- [Testing, Linting & Production Builds](#testing-linting--production-builds)
- [API Overview (`/api/v1`)](#api-overview-apiv1)
- [Additional Documentation](#additional-documentation)

---

## Platform Capabilities

| Portal / Layer | Key Features |
| --- | --- |
| **Public Discovery & Landing** | Specialist & doctor directory with search, filtering, and sorting; session detail modal; real-time slot availability via SSE (`/api/v1/public/availability/stream`); published hospital notices; and approved patient ratings/reviews. |
| **Patient Portal (`/patient/*`)** | Self-registration and encrypted profile management; session discovery with live slot updates; sequential appointment booking (`BR-02`/`BR-03`); 3-hour unpaid cancellation window (`BR-04`); live queue tracker (`nowServing`, `patientsAhead`, `Asia/Colombo` ETA); private online consultation chat; printable consultation summaries & prescriptions; live notifications bell; and post-visit feedback. |
| **Doctor Portal (`/doctor/*`)** | Assigned clinic schedule (`Asia/Colombo` today view & paginated session history); live clinic queue console (`Start session`, `Mark arrived`, `Call next patient`, `Complete`, `No-show`, `End session`); encrypted consultation notes & prescriptions with append-only revision history (`BR-07`); and real-time online consultation chat. |
| **Manager / Reception Portal (`/staff/*`)** | Specialisation, consultation room, and doctor profile management; clinic session scheduling with doctor/room conflict detection (`BR-01`), delay handling with automatic slot recalculation (`BR-06`), and cancellation with refunds/alerts; front-desk reception queue (check-in, cash/card payment recording, patient lookup, walk-in booking); operational & daily revenue reports; notice publishing; and feedback moderation. |
| **Administration Portal (`/admin/*`)** | Staff provisioning via one-time activation codes (`DOCTOR` & `MANAGER`); account directory (`activate`, `deactivate`, `unlock`, `reset-password`); append-only security audit log viewer with action, actor, target, and date filtering (`FR-021`); and 24-hour system telemetry overview. |
| **Security & Privacy** | RS256 stateless JWT stored in `HttpOnly` cookies via Next.js BFF; CSRF double-submit & Origin/Fetch-Metadata protection; JWT revocation (`revoked_tokens`); brute-force lockout & HMAC-scoped rate limiting; separate AES-256-GCM encryption keys for PII vs. clinical records (visit reasons, diagnoses, prescriptions, chat); HMAC-SHA256 blind indexes (`email_hmac`, `nic_hmac`); and strict role/ownership access control. |
| **Real-Time Messaging** | Authenticated STOMP over WebSocket (`/ws`) using short-lived WS-only JWTs (`/api/v1/auth/ws-token`) for live queue progress, slot changes, private consultation chat, and personal notifications, plus public SSE for unauthenticated landing availability. |

---

## Architecture & Technology Stack

```mermaid
flowchart LR
    Browser[Browser Client]
    Next[Next.js 16 App Router + BFF]
    Spring[Spring Boot 4 API + STOMP + SSE]
    DB[(PostgreSQL 18 / Flyway V1-V10)]

    Browser -->|"Same-origin /api/v1 (HttpOnly Cookie + CSRF)"| Next
    Next -->|"Validated server-side proxy"| Spring
    Browser -->|"STOMP /ws (WS-only JWT) & Public SSE"| Spring
    Spring --> DB
```

| Layer | Technology | Version |
| --- | --- | --- |
| **Frontend Framework** | Next.js (App Router) + React | `16.4.6` / `19.3.0` |
| **Language & Styling** | TypeScript + Tailwind CSS + Lucide Icons | `5.x` / `4.3.3` |
| **Frontend Testing** | Vitest + ESLint | `4.1.12` / `9.x` |
| **Backend Framework** | Spring Boot (WebMVC, Security, Data JPA, WebSocket, Actuator) | `4.1.2` |
| **Runtime & Build** | Java + Maven Wrapper (`mvnw` / `mvnw.cmd`) | Java `25` |
| **JWT & Crypto** | Nimbus JOSE + JWT (`RS256`), AES-256-GCM, HMAC-SHA256, BCrypt | `10.11` |
| **Database & Migrations** | PostgreSQL + Flyway (`V1`–`V10`) | PostgreSQL `16+` / `18` |
| **Node Runtime** | Node.js | `24+` |

---

## Repository Structure

```text
medichannel/
├── backend/
│   ├── src/main/java/com/medichannel/backend/   # Controllers, services, entities, security & config
│   ├── src/main/resources/db/migration/         # Flyway SQL migrations (V1–V10)
│   ├── src/main/resources/db/seed/              # Classpath dev sample data seed script
│   ├── scripts/                                 # Standalone SQL dev seed & PostgreSQL verification scripts
│   ├── run-local.ps1                            # Local Windows backend launcher (loads .env + dev keys + dev profile)
│   └── .env.example                             # Backend environment template
├── frontend/
│   ├── app/                                     # Next.js App Router portals & /api/v1 BFF routes
│   ├── components/                              # Editorial Swiss Healthcare UI components
│   ├── lib/                                     # API contracts, BFF security helpers, STOMP/SSE client
│   ├── tests/                                   # Vitest unit, contract, security & UI tests
│   └── .env.example                             # Frontend server-side BFF environment template
├── database/
│   └── schema.sql                               # Consolidated PostgreSQL schema synchronized with Flyway V1–V10
├── docs/                                        # Onboarding, local secrets, architecture & deployment guides
└── .github/workflows/ci.yml                     # CI verification & deployment pipeline
```

---

## How to Run Locally

### Prerequisites

- **Java 25** (JDK 25 on `PATH`)
- **Node.js 24+** and **npm**
- **PostgreSQL 16+ / 18** running locally
- **Git**

> A standalone Maven installation is not required — use the included Maven Wrapper (`backend/mvnw.cmd` on Windows, `backend/mvnw` on Linux/macOS).

### 1. Clone the Repository

```bash
git clone https://github.com/darshaanuradha/medichannel.git
cd medichannel
```

### 2. Create the Local PostgreSQL Database

Create a disposable local database (default name: `medichannel_dev`):

```sql
CREATE DATABASE medichannel_dev;
```

### 3. Generate Local Development Cryptographic Keys

Follow [docs/local-development-secrets.md](docs/local-development-secrets.md) to generate the local AES-256, HMAC, versioned key-ring, and RSA-2048 JWT key files in `%LOCALAPPDATA%\MediChannel\dev-secrets\` (Windows) or supply the equivalent environment variables on Linux/macOS.

### 4. Configure Environment Files

#### Backend (`backend/.env`)

```powershell
Set-Location backend
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

Set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` in `backend/.env` to point to your local PostgreSQL instance (e.g. `jdbc:postgresql://localhost:5432/medichannel_dev`).

#### Frontend (`frontend/.env.local`)

```powershell
Set-Location frontend
if (-not (Test-Path .env.local)) { Copy-Item .env.example .env.local }
```

### 5. Run the Backend API (Port `8080`)

#### Windows (PowerShell — Recommended)

```powershell
Set-Location backend
.\run-local.ps1 -ValidateOnly   # Optional: verify .env & key file formats
.\run-local.ps1                 # Starts Spring Boot on :8080 with dev profile + automatic sample seeding
```

`run-local.ps1` automatically:
- Loads `backend/.env` and `%LOCALAPPDATA%\MediChannel\dev-secrets\`
- Defaults `SPRING_PROFILES_ACTIVE=dev` and `MEDICHANNEL_SEED_DEV_ENABLED=true`
- Runs Flyway migrations `V1`–`V10`
- Runs the idempotent dev sample data seeder on startup (pass `-NoSeed` to skip)

#### Linux / macOS

Export all required [Backend Environment Variables](#backend-environment-variables) (including `SPRING_PROFILES_ACTIVE=dev`), then run:

```bash
cd backend
./mvnw spring-boot:run
```

#### Verify Backend Health

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/health
Invoke-RestMethod http://localhost:8080/api/v1/db-health
```

### 6. Run the Frontend Application (Port `3000`)

In a second terminal:

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open **http://localhost:3000** in your browser.

---

## Environment Variables Reference

> **Security Rule:** Never commit `.env`, `.env.local`, or private keys to Git. Backend secrets, database credentials, encryption keys, and JWT keys must **never** be placed in frontend configuration or `NEXT_PUBLIC_*` variables.

### Backend Environment Variables

| Variable Name | Required | Default / Example | Description |
| --- | :---: | --- | --- |
| `DB_URL` | Yes | `jdbc:postgresql://localhost:5432/medichannel_dev` | PostgreSQL JDBC connection URL |
| `DB_USERNAME` | Yes | `postgres` | PostgreSQL database username |
| `DB_PASSWORD` | Yes | *(local secret)* | PostgreSQL database password |
| `MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY` | Yes | *(32-byte Base64)* | AES-256-GCM key for encrypting user emails & patient PII (`MEDICCHANNEL_*` legacy alias still supported) |
| `MEDICHANNEL_SECURITY_CLINICAL_ENCRYPTION_KEY` | Yes | *(32-byte Base64)* | Separate AES-256-GCM key for clinical records (visit reasons, consultation notes, prescriptions, chat messages) |
| `MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY` | Yes | *(≥ 32 UTF-8 bytes)* | HMAC-SHA256 key for deterministic blind indexes (`email_hmac`, `nic_hmac`) |
| `MEDICHANNEL_SECURITY_JWT_PRIVATE_KEY_PEM` | Yes | *(PKCS#8 RSA PEM)* | RSA private key for signing RS256 access and WS tokens (`run-local.ps1` binds `MEDICHANNEL_SECURITY_JWT_PRIVATEKEYPEM`) |
| `MEDICHANNEL_SECURITY_JWT_PUBLIC_KEY_PEM` | Yes | *(X.509 RSA PEM)* | Matching RSA public key for verifying RS256 JWTs (`run-local.ps1` binds `MEDICHANNEL_SECURITY_JWT_PUBLICKEYPEM`) |
| `MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_ACTIVE_KEY_VERSION` | Yes | `1` | Active key version (`1..32767`) for staff activation-code HMAC digests |
| `MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_KEY_RING` | Yes | `1=<32-byte-base64>;...` | Versioned key ring for staff activation-code HMAC verification |
| `MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_ACTIVE_KEY_VERSION` | Yes | `1` | Active key version for encrypted staff display names |
| `MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_KEY_RING` | Yes | `1=<32-byte-base64>;...` | Versioned AES-256 key ring for staff display names (must be distinct from other rings) |
| `MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_ACTIVE_KEY_VERSION` | Yes | `1` | Active key version for distributed rate-limit scope digests |
| `MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_KEY_RING` | Yes | `1=<32-byte-base64>;...` | Versioned HMAC key ring for rate-limit scope hashing (must be distinct from other rings) |
| `MEDICHANNEL_CORS_ALLOWED_ORIGINS` | No | `http://localhost:3000` | Comma-separated allowed browser origins for REST CORS and STOMP WebSocket connections |
| `SERVER_PORT` | No | `8080` | Spring Boot HTTP listener port |
| `SPRING_PROFILES_ACTIVE` | No | `dev` *(via `run-local.ps1`)* | Active Spring profile; `dev` enables startup sample seeding and `dev-seed:` label decoding |
| `MEDICHANNEL_SEED_DEV_ENABLED` | No | `true` *(under `dev` profile)* | Controls `DevSampleDataSeedRunner` on startup (`false` disables seeding; ignored outside `dev`) |
| `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED` | No | `false` | Optional guarded first-`ADMIN` bootstrap (`true` or `false`); keep `false` outside initial setup |
| `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL` | Conditional | *(admin email)* | Required only when `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED=true` |
| `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD` | Conditional | *(strong password)* | Required only when `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED=true` |

### Frontend Environment Variables (Server-Side Next.js BFF)

| Variable Name | Required | Default / Example | Description |
| --- | :---: | --- | --- |
| `MEDICHANNEL_BACKEND_URL` | Yes | `http://localhost:8080/api/v1` | Upstream Spring Boot `/api/v1` base URL used by server-side Next.js BFF route handlers (must be HTTPS in standard production) |
| `MEDICHANNEL_PUBLIC_ORIGIN` | Production | `https://medichannel.example` | Canonical browser-visible origin used for CSRF/Origin verification in production (e.g. `http://18.140.113.216` in demo HTTP mode) |
| `MEDICHANNEL_WS_URL` | No | `ws://localhost:8080/ws` | Explicit STOMP WebSocket URL; derived automatically from `MEDICHANNEL_BACKEND_URL` / `MEDICHANNEL_PUBLIC_ORIGIN` if omitted |
| `MEDICHANNEL_DEMO_HTTP` | No | `false` | Set `true` **only** for the documented temporary HTTP demo deployment; must be `false` in local dev and HTTPS production |
| `AUTH_COOKIE_SECURE` | No | `false` (dev) / `true` (prod) | Sets the `Secure` flag on session cookies; must be `true` in HTTPS production and `false` only in local HTTP dev or demo HTTP mode |

---

## Database Migrations & Automatic Dev Seeding

- **Schema Migrations:** Flyway runs automatically on backend startup (`backend/src/main/resources/db/migration/V1__*.sql` through `V10__*.sql`), kept synchronized with [database/schema.sql](database/schema.sql).
- **Automatic Local Dev Seeding:** When running with the `dev` profile against a local PostgreSQL host (`localhost`, `127.0.0.1`, `[::1]`, or `host.docker.internal`), [DevSampleDataSeedRunner.java](backend/src/main/java/com/medichannel/backend/config/DevSampleDataSeedRunner.java) executes [dev-sample-data.sql](backend/src/main/resources/db/seed/dev-sample-data.sql) automatically and idempotently on startup.
  - Reuses existing real registered `CUSTOMER` and `MANAGER` accounts when present.
  - Seeds sample specialisations, consultation rooms, doctor profiles, past/live/upcoming clinic sessions, appointments, payments, notices, feedback, and notifications.
  - Never executes against remote/production databases or automated test runs.
- **Manual Seeding (Optional):** You can also run the standalone SQL script directly with `psql`:

```powershell
psql -h localhost -p 5432 -U postgres -d medichannel_dev -v ON_ERROR_STOP=1 -f backend/scripts/seed-dev-sample-data.sql
```

---

## Testing, Linting & Production Builds

### Frontend Verification (from `frontend/`)

```powershell
npm run lint          # ESLint
npx tsc --noEmit      # TypeScript strict type check
npm test              # Vitest unit, contract, security & UI suites
npm run build         # Production Next.js build
```

For production HTTPS builds, supply the production BFF variables:

```powershell
$env:MEDICHANNEL_BACKEND_URL="https://api.medichannel.example/api/v1"
$env:MEDICHANNEL_PUBLIC_ORIGIN="https://medichannel.example"
$env:AUTH_COOKIE_SECURE="true"
$env:MEDICHANNEL_DEMO_HTTP="false"
npm run build
```

### Backend Verification (from `backend/`)

Full verification suite (requires local PostgreSQL):

```powershell
.\mvnw.cmd clean verify
```

Database-free unit and MockMvc test suite:

```powershell
.\mvnw.cmd clean test "-Dtest=!BackendApplicationTests,!RateLimitPostgresIntegrationTest,!StaffActivationPostgresIntegrationTest,!StaffActivationPostgresMigrationTest,!DoctorConsultationServiceTest,!DoctorDemoFixtureTest,!DoctorQueueConcurrencyTest,!DoctorQueueServiceTest,!DoctorScheduleServiceTest"
```

---

## API Overview (`/api/v1`)

| Domain | Endpoints |
| --- | --- |
| **Health & Auth** | `GET /health`, `GET /db-health`, `POST /auth/register`, `POST /auth/login`, `GET /auth/me`, `POST /auth/logout`, `POST /auth/ws-token`, `POST /auth/activate-staff`, `POST /auth/first-login-password` |
| **Public Discovery** | `GET /public/specialisations`, `GET /public/doctors`, `GET /public/sessions/{id}`, `GET /public/notices`, `GET /public/feedback`, `GET /public/availability/stream` |
| **Patient / Customer** | `GET/PUT /customers/me/profile`, `GET /customers/me/dashboard`, `GET /sessions`, `POST /appointments`, `GET /appointments/me`, `POST /appointments/{id}/cancel`, `GET /appointments/{id}/consultation`, `GET/POST /appointments/{id}/messages`, `GET/POST /appointments/{id}/feedback` |
| **Notifications** | `GET /notifications`, `GET /notifications/unread-count`, `POST /notifications/{id}/read`, `POST /notifications/read-all` |
| **Doctor** | `GET /doctor/sessions`, `GET /doctor/sessions/{id}/appointments`, `POST /doctor/sessions/{id}/start\|call-next\|end`, `POST /doctor/sessions/{id}/appointments/{id}/arrive\|complete\|no-show`, `GET/PUT /doctor/sessions/{id}/appointments/{id}/consultation`, `GET .../consultation/history`, `GET/POST .../messages` |
| **Manager / Reception** | CRUD & lifecycle endpoints for `/manager/specialisations`, `/manager/rooms`, `/manager/doctors`, `/manager/sessions` (`delay`, `cancel`), `/manager/appointments` (`patients`, `walk-in`, `arrive`, `payment`), `/manager/reports/daily-revenue\|doctor-load\|operational-summary`, `/manager/notices`, `/manager/feedback` |
| **Administration** | `/admin/staff-accounts` (`activation-code`), `/admin/accounts` (`activate`, `deactivate`, `unlock`, `reset-password`), `GET /admin/audit-events`, `GET /admin/system-overview` |

---

## Additional Documentation

- [Windows Developer Onboarding](docs/team-onboarding.md)
- [Local Development Secrets & Key Generation](docs/local-development-secrets.md)
- [System Architecture](docs/engineering/architecture.md)
- [Deployment Overview](docs/deployment-overview.md)
- [Assignment Specification](docs/assignment/assignment-specification.md)
- [Backend README](backend/README.md) · [Frontend README](frontend/README.md)
