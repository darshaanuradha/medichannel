# MediChannel Project Progress

**Last updated:** 11 December 2026
**Current branch:** `feture/booking`
**Assignment authority:** The user-selected populated Markdown specification; the Section 15 choice over DEP-002 and the DOCX is recorded in [decision-log.md](./decision-log.md).

## Current status

| Work area | Status | Verified state |
|---|---|---|
| Health/CRUD foundation | PARTIALLY COMPLETED | Backend source contains health and CRUD-test routes; backend `clean verify` is recorded as passing, but these routes are not healthcare workflows. |
| MediChannel Manager workflows (`MN-01`–`MN-04`, `FR-018`, `FR-019`) | IMPLEMENTED BUT NOT VERIFIED | Full backend REST endpoints (`/api/v1/manager/**`, `/api/v1/public/feedback`, `/api/v1/customer/feedback`), BFF allowlists, JUnit 5 unit/security test suites, and Next.js `/staff/**` UI pages (`dashboard`, `rooms`, `doctors`, `sessions`, `appointments`, `reports`, `notices`, `feedback`) are implemented; end-to-end Maven/Vitest/PostgreSQL/browser execution remains pending. |
| Real-time STOMP/WebSockets & Notifications (`RT-01`, `RT-02`, `RT-04`, `RT-SEC`) | PARTIALLY COMPLETED | STOMP `/ws` + `/ws-sockjs` broker, JWT `CONNECT` + destination `SUBSCRIBE`/`SEND` authorization, `Notification` entity/API (`/api/v1/notifications/**`), post-commit `@TransactionalEventListener(AFTER_COMMIT)` publishers, browser `realtime-client.ts`, shared `NotificationBell.tsx` in `Header.tsx`, and live `/staff/sessions` + `/staff/appointments` listeners are implemented with unit/security tests; doctor/customer real-time UI triggers and live runtime tests remain open. |
| MediChannel domain workflows (Customer / Doctor) | PARTIALLY COMPLETED | Stages 1-2 add backend session discovery, customer booking/history/cancellation, feedback submission, and a doctor-owned appointment queue with lifecycle transitions. Patient-profile onboarding, doctor session listing, patient-name decryption, and consultation chat UI remain incomplete/unverified. |
| Authentication, authorization, privacy, and encryption | PARTIALLY COMPLETED | Login, random JWT `jti`, revocation-aware filtering, current-token logout, route authorization across all four roles + STOMP channels, five-failure/15-minute lockout, public CUSTOMER registration, first-ADMIN bootstrap, V6 account-status mapping, ADMIN staff provisioning/activation/reissue, PostgreSQL rate limits, frontend auth routes, CSRF/Origin, `PRIV-001` masking/redaction, and bounded BFF forwarding are implemented with focused tests. Production proxy/key/cleanup configuration remains unverified. |
| Authentication/security contract | PARTIALLY COMPLETED | The conditional approval is recorded in [authentication-security-contract.md](./authentication-security-contract.md). Auth route handlers, CSRF/Origin validation, Secure-by-default cookies, WebSocket `/api/v1/realtime/session` hand-off, and gated demo HTTP config exist; production systemd/Nginx TLS/`wss://` configuration remains unverified. |
| Sessions, booking, payments, medical records, and realtime | PARTIALLY COMPLETED | Session CRUD/delay/cancel with overlap locks, booking/history/cancellation, reception check-in, cash/card payment recording, walk-in booking, doctor queue/status, and queue/availability/notification STOMP streams now exist; live PostgreSQL/V7 runtime verification and clinical consultation records remain open. |
| Database schema/source reconciliation | COMPLETED | The user-supplied schema-only dump was structurally compared with V1/V2 and `database/schema.sql` and matches. V1–V5 are verified successful on local `medichannel_dev`; no migration was run in this task. |
| Assignment test/delivery evidence | PARTIALLY COMPLETED | Added 32-case Manager & Real-Time test evidence matrix in [manager-test-evidence.md](./manager-test-evidence.md) referencing JUnit 5 suites and manual/live verification steps; test suite execution and final PDF report assembly remain open. |
| Documentation audit and synchronization | COMPLETED | Maintained engineering documentation (`requirements-traceability.md`, `progress.md`, `manager-test-evidence.md`) synchronized to checked-in source. |
| Frontend editorial redesign | COMPLETED — SOURCE, TEST, AND LOCAL BROWSER SCOPE | Replaced the generic blue SaaS/public landing treatment with a warm-neutral and forest-teal editorial system across public, auth, role-shell, customer appointment, and doctor queue surfaces. Preserved existing API/auth/realtime contracts. `npm test` passed 379 tests, ESLint and TypeScript passed, secure process-only production build passed, and desktop/mobile browser checks confirmed the hero/search/menu and no mobile horizontal overflow. Live backend/API-backed content remained unavailable and was not claimed as verified. |
| Manager live queue initialization | COMPLETED — SOURCE AND TEST SCOPE | Added `currentAppointmentNumber` to the manager session response and initialized the reception `Now Serving` badge from loaded session state before realtime events arrive. Clean backend manager-session tests passed 9/9; frontend suite passed 380 tests; TypeScript, ESLint, production build, and diff checks passed. Live WebSocket/database verification remains outstanding. |
| Admin user-management styling | COMPLETED — SOURCE AND TEST SCOPE | Fixed the Turbopack CSS-module export failure that left account form class names undefined. Replaced module references in account and audit components with explicit shared global classes, removed the unused module file, added missing staff-onboarding styles, standardized the account/activation tabs, and preserved the shared role-shell/sidebar across all roles. Focused admin/staff tests passed 74/74; full frontend suite passed 382 tests; TypeScript, ESLint, production build, and diff checks passed. |

These are project progress statuses, not claims that assignment requirements are complete. Detailed requirement-by-requirement statuses are in [requirements-traceability.md](./requirements-traceability.md).

## Frontend editorial redesign — 11 December 2026

- **Status:** COMPLETED — source, tests, build, and local browser scope.
- Replaced decorative blobs, glassmorphism, gradients, floating cards, repeated rounded cards, and generic blue SaaS styling with an editorial healthcare system using warm neutrals, forest teal, muted amber accents, Fraunces display typography, DM Sans interface typography, grid-based structure, clear dividers, purposeful status treatment, and a restrained animated 3D clinical motif behind the hero.
- Reworked the public hero as an asymmetric booking workspace with a real search form and an operational three-step booking route; preserved live doctor/session APIs and realtime availability subscriptions.
- Applied shared styling to authentication, role navigation, dashboard shells, patient appointments, doctor queue, availability, confirmations, loading/error/empty states, and responsive layouts.
- Added explicit available/limited/full appointment cues using real remaining-slot values and status tones for queue states.
- Removed unsupported public claims about "verified" specialists, encrypted chat/records, and an under-one-minute registration promise.
- **Verification:** `npm test` passed 24 files / 382 tests; `npm run lint` passed; `npx tsc --noEmit --incremental false` passed; `npm run build` passed with process-only `AUTH_COOKIE_SECURE=true` and `MEDICHANNEL_DEMO_HTTP=false`; `git diff --check` passed. Browser checks at 1440px and 390px confirmed the hero, search, booking route, mobile menu, and no horizontal overflow.
- **Boundary:** The live backend was unavailable, so public API-backed data showed existing error/loading states. No live booking, database, authentication, or deployment behavior was added or claimed.
- **Files changed:** `frontend/app/(auth)/layout.tsx`, `frontend/app/(public)/layout.tsx`, `frontend/app/globals.css`, `frontend/components/appointments/CustomerAppointments.tsx`, `frontend/components/appointments/DoctorAppointments.tsx`, `frontend/components/common/PageHeader.tsx`, `frontend/components/navigation/Header.tsx`, `frontend/components/navigation/Sidebar.tsx`, `frontend/components/patient/PatientDashboardOverview.tsx`, `frontend/components/public/PublicFeedbackSection.tsx`, `frontend/components/public/PublicLandingExperience.tsx`, `frontend/constants/navigation.ts`, and `frontend/tests/public-landing-ui.test.ts`.

## Phase 6–10 Manager Portal & Real-Time Notifications — 10 December 2026

- **Status:** IMPLEMENTED BUT NOT VERIFIED — source, tests, and documentation completed; terminal/Maven/Vitest execution and live PostgreSQL/browser verification remain to be run locally.
- **MN-01 Master Data (Specialisations, Rooms, Doctor Profiles):**
  - Backend: `ManagerSpecialisationController`, `ManagerRoomController`, `ManagerDoctorController`, `ManagerSpecialisationService`, `ManagerRoomService`, `ManagerDoctorService`, plus unit/security suites (`ManagerMasterDataServiceTest`, `ManagerCatalogAndSessionSecurityTest`).
  - Frontend: `/staff/rooms` (`ManagerRoomsPanel.tsx`) and `/staff/doctors` (`ManagerDoctorsPanel.tsx`) wired through `manager-api.ts` and `server-bff.ts`.
- **MN-02 Clinic Sessions, Delays & Cancellations:**
  - Backend: `ManagerSessionController`, `ManagerSessionService` (`BR-01` constraints, `BR-02` pessimistic-locked doctor/room overlap checks, `BR-06` delay recalculation, cascading active-appointment cancellation, `AuditLog` entries, and affected-patient notifications), tested in `ManagerSessionServiceTest` and `ManagerCatalogAndSessionSecurityTest`.
  - Frontend: `/staff/sessions` (`ManagerSessionsPanel.tsx`) with live `/topic/sessions/{sessionId}/availability` (`RT-02`) updates.
- **MN-03 Reception Operations (Arrivals, Payments & Walk-ins):**
  - Backend: `ManagerReceptionController`, `ManagerReceptionService` (masked patient phones, `BOOKED -> ARRIVED`, exact-fee `CASH`/`CARD` `Payment` creation, `createWalkIn` delegating to `AppointmentService.book`, `AuditLog` records, zero clinical/reason data), tested in `ManagerReceptionServiceTest` and `ManagerReceptionAndReportSecurityTest`.
  - Frontend: `/staff/appointments` (`ManagerReceptionPanel.tsx`) with live `/topic/sessions/{sessionId}/queue` (`RT-01`) status and "Now Serving" updates.
- **MN-04 / FR-019 Operational Reports & Manager Dashboard:**
  - Backend: `ManagerReportController`, `ManagerReportService` implementing `/api/v1/manager/reports/daily-revenue`, `doctor-load`, and `operational-summary` (appointments per day, physical vs. online split, no-show rate, top doctors ranking, approved average ratings) across `Asia/Colombo` date ranges, tested in `ManagerReportServiceTest` and `ManagerReceptionAndReportSecurityTest`.
  - Frontend: `/staff/dashboard` (live `Asia/Colombo` today KPIs) and `/staff/reports` (`ManagerReportsPanel.tsx`).
- **FR-018 / FR-14 Notices & Feedback Moderation:**
  - Backend: `ManagerNoticeController`, `ManagerFeedbackController`, `PublicDiscoveryController` (`/api/v1/public/notices`), `PublicFeedbackController` (`/api/v1/public/feedback`), `CustomerFeedbackController` (`/api/v1/customer/feedback`), `ManagerNoticeService`, `ManagerFeedbackService`, `PublicFeedbackService`, tested in `ManagerNoticeAndFeedbackServiceTest` and `ManagerNoticeAndFeedbackSecurityTest`.
  - Frontend: `/staff/notices` (`ManagerNoticesPanel.tsx`) and `/staff/feedback` (`ManagerFeedbackPanel.tsx`).
- **FR-016 / RT-01 / RT-02 / RT-04 / RT-SEC Real-Time STOMP & Notifications:**
  - Backend: `Notification`, `NotificationRepository`, `NotificationService`, `NotificationController` (`/api/v1/notifications/**`), `WebSocketConfig` (`/ws`, `/ws-sockjs`, `/topic`, `/queue`, `/user`), `WebSocketAuthChannelInterceptor` (JWT `CONNECT`, destination/ownership/cross-user `SUBSCRIBE` checks, `SEND` topic-forgery denial), and `RealtimeEventListener` (`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`), hooked into `ManagerSessionService`, `ManagerReceptionService`, `AppointmentService`, and `DoctorAppointmentService`. Covered by `RealtimeNotificationAndWebSocketTest` and `NotificationControllerSecurityTest`.
  - Frontend: `GET /api/v1/realtime/session`, `frontend/lib/notifications-api.ts`, zero-dependency STOMP 1.2 client `frontend/lib/realtime-client.ts`, `NotificationBell.tsx` mounted in `Header.tsx` (`DashboardLayout.tsx`), and live session/queue listeners in `ManagerSessionsPanel.tsx` / `ManagerReceptionPanel.tsx`.
- **Documentation & Test Evidence:**
  - Created [manager-test-evidence.md](./manager-test-evidence.md) (32 structured test cases) and updated [requirements-traceability.md](./requirements-traceability.md) and this log.

## Spring constructor-injection correction — 4 December 2026

- **Status:** PARTIALLY COMPLETED — confirmed fix and DB-free focused verification; the full backend suite was not run.
- Scanned 52 declared Spring-managed application types: stereotype/configuration classes, the application and configuration-properties types, Spring Data repositories, and the `JwtService` factory bean. Also reviewed constructor injection, all `@Bean` methods, Lombok annotations, and test constructors.
- Fixed `SessionDiscoveryService` by selecting its public production constructor with `@Autowired`; retained the package-private `Clock` constructor for tests. Added a Spring-context regression test that does not start the application or connect to a database. `AppointmentService` already had explicit constructor selection. Other multi-constructor services already select production constructors; `JwtService` is constructed directly by its `@Bean` method.
- **Checks:** `git diff --check` passed. `Set-Location backend; .\mvnw.cmd clean -DskipTests compile` compiled 99 source files and passed. The DB-free selection `.\mvnw.cmd '-Dtest=SessionDiscoveryServiceTest,JwtServiceTest,AppointmentServiceTest,AuthenticationServiceTest,RevokedTokenServiceTest,StaffActivationServiceTest,AdminStaffAccountServiceTest' test` passed 91 tests (0 failures, 0 errors, 0 skipped).
- The full `.\mvnw.cmd test` was not run: `BackendApplicationTests` loads the normal datasource/Flyway configuration, and the PostgreSQL integration/migration tests invoke Flyway. Running them could execute prohibited database/migration operations. No application startup, database connection, SQL, or migration was performed.
- **Files modified for this task:** `SessionDiscoveryService.java`, `SessionDiscoveryServiceTest.java`, `current-state.md`, and `progress.md`.

## Stage 1 customer booking backend — 4 December 2026

- **Status:** PARTIALLY COMPLETED — source and focused test scope only.
- Added JPA mappings for `patients`, `doctors`, `sessions`, and `appointments`, using V2 column types/nullability and the intended V7 room/status contract.
- Added public paginated session discovery at `GET /api/v1/sessions`, CUSTOMER booking at `POST /api/v1/appointments`, and CUSTOMER-owned paginated history at `GET /api/v1/appointments/me`.
- Booking derives the patient row from the JWT principal, holds a pessimistic session-row lock in the transaction, allocates `MAX(appointment_number) + 1` across all statuses, enforces capacity/active uniqueness/cutoffs, writes `BOOKED`/`pending`, and calculates the Asia/Colombo estimate.
- Approved contract decisions are in [decision-log.md](./decision-log.md), DEC-024. Missing customer profiles return a conflict; profile creation was explicitly excluded from this stage.
- **Tests:** `mvn -f backend\pom.xml "-Dtest=AppointmentServiceTest,SessionDiscoveryServiceTest,BookingApiSecurityTest,GlobalExceptionHandlerTest" test` — 18 passed, 0 failures/errors/skips. An earlier targeted run had 7 strict-Mockito unnecessary-stubbing errors; the setup was corrected and the final run passed.
- No PostgreSQL was connected to, no SQL or Flyway was executed, and no migration was added. Consequently, row-lock behavior/native-query execution and the V7 target schema are not database-verified. No full suite was run because existing integration tests use PostgreSQL.
- **Files created:** `Appointment.java`, `Doctor.java`, `Patient.java`, `Session.java`; `AppointmentController.java`, `SessionController.java`; `AppointmentResponse.java`, `BookAppointmentRequest.java`, `PageResponse.java`, `SessionDiscoveryResponse.java`; `AppointmentRepository.java`, `DoctorRepository.java`, `PatientRepository.java`, `SessionRepository.java`; `AppointmentService.java`, `SessionDiscoveryService.java`; `BookingConflictException.java`, `PatientProfileMissingException.java`, `SessionNotFoundException.java`; `AppointmentServiceTest.java`, `BookingApiSecurityTest.java`, `SessionDiscoveryServiceTest.java`.
- **Files modified:** `SecurityConfig.java`, `GlobalExceptionHandler.java`, and engineering status/decision/traceability documents.
- **Remaining blockers:** existing CUSTOMER registration creates no patient profile; V2 alone has lowercase statuses and NOT NULL `sessions.room_id`; V7 is source-only here; no PostgreSQL concurrency test or frontend connection.

## Stage 2 appointment cancellation and doctor queue — 4 December 2026

- **Status:** PARTIALLY COMPLETED — source and focused test scope only.
- Added CUSTOMER-only `POST /api/v1/appointments/{appointmentId}/cancel`. The service locks the appointment using both appointment and authenticated patient IDs; permits only `appointments.payment_status=pending`; uses Asia/Colombo and allows cancellation with exactly three hours remaining, rejecting less than three hours; sets `CANCELLED` and `cancelled_at`; and never deletes or changes the permanent appointment number.
- Per user-approved DEC-025, the appointment payment status remains `pending`. If the optional unique `payments` row exists and is pending, the service locks it and marks its transaction status `cancelled` in the same transaction. An inconsistent non-pending transaction fails closed. V2 allows zero or one payment row; no payment-recording workflow exists yet.
- Added DOCTOR-only `GET /api/v1/doctor/sessions/{sessionId}/appointments` and `PATCH /api/v1/doctor/appointments/{appointmentId}/status`. The queue/status operations resolve the doctor from the authenticated user and require the session to belong to that doctor. Queue output contains appointment/session IDs, patient ID, appointment number/status, and type only. No encrypted/private patient fields are returned.
- Doctor transitions follow DEC-025: reception owns `ARRIVED`; physical `ARRIVED -> IN_CONSULTATION`; online `BOOKED -> IN_CONSULTATION`; `IN_CONSULTATION -> COMPLETED`; `NO_SHOW` only from physical BOOKED/ARRIVED or online BOOKED before consultation. Other transitions fail with conflict.
- **Tests:** `mvn -f backend\pom.xml clean "-Dtest=AppointmentServiceTest,DoctorAppointmentServiceTest,SessionDiscoveryServiceTest,BookingApiSecurityTest,GlobalExceptionHandlerTest" test` — 39 passed, 0 failures, 0 errors, 0 skipped. The first run had one strict-Mockito unnecessary-stubbing error; test setup was narrowed and the clean targeted run passed.
- No root API endpoint-contract script was found. Runtime probes were not run because starting the backend may connect to a database, which this task forbids. No SQL, Flyway, database, migration, deployment, commit, or push was performed. The unit/MVC tests do not establish PostgreSQL locking, transaction rollback, or V7 runtime compatibility.
- **Files added:** `Payment.java`, `PaymentRepository.java`, `DoctorAppointmentController.java`, `DoctorAppointmentService.java`, `DoctorAppointmentQueueItem.java`, `UpdateAppointmentStatusRequest.java`, `AppointmentNotFoundException.java`, `DoctorProfileMissingException.java`, `DoctorAppointmentServiceTest.java`.
- **Files modified:** `Appointment.java`, `AppointmentRepository.java`, `DoctorRepository.java`, `AppointmentService.java`, `AppointmentController.java`, `SecurityConfig.java`, `GlobalExceptionHandler.java`, `AppointmentServiceTest.java`, `BookingApiSecurityTest.java`, and engineering tracking documents.
- **Remaining gaps:** patient name cannot be safely returned until a patient-field decryption/key contract exists; manager reception check-in, session start/end/call-next, frontend confirmation/queue screens, and WebSocket updates are not implemented. Existing registration still does not create patient profiles, and V7 remains unapplied/unverified.

## Stage 3C.3 customer booking and doctor queue frontend — 4 December 2026

- **Status:** PARTIALLY COMPLETED — frontend source and mocked test scope. The existing booking API endpoints are connected through the shared same-origin BFF; no live backend/database behavior is verified.
- The customer appointment page now browses public bookable sessions with date/type filters and doctor, specialisation, date/time, session type, fee, room, and availability details. Booking requires confirmation and displays the returned booking reference, appointment number, and estimate. The page lists only the authenticated customer's paginated appointment history, including appointment/payment status, and requires confirmation before cancellation. It refreshes history and available sessions after successful writes.
- The doctor appointment page loads a paginated queue using the existing doctor-owned session queue endpoint; it displays appointment number, patient ID, type, and status only. It offers only DEC-025 transitions, uses PATCH via the shared helper, and refreshes the queue after an update. The queue response validator/rendering excludes patient ciphertext and other private fields.
- The backend does not expose a doctor-owned session-list endpoint. To avoid inventing a route or guessing the doctor's ID, the page accepts a session ID as input and relies on the backend to verify ownership; listing a doctor's sessions remains blocked pending an approved backend API.
- The catch-all BFF allowlist now forwards public session discovery, customer booking/history/cancellation, doctor queue, and doctor status updates. It preserves server-side JWT forwarding, requires Origin/CSRF checks for writes, bounds request bodies, validates exact booking/status payload shapes, handles bodyless cancellation, and converts the known missing-customer-profile conflict into a safe, explicit message. No patient profile is created.
- **Tests:** `npx vitest run tests/booking-bff.test.ts tests/booking-ui.test.ts tests/server-bff.test.ts tests/crud-route.test.ts` — 89 passed across 4 files. `npm test` — 272 passed across 13 files. `npx tsc --noEmit --incremental false` passed. `npm run lint` passed after fixing React effect state updates flagged on the first run. `npm run build` passed with process-only `AUTH_COOKIE_SECURE=true` and `MEDICHANNEL_DEMO_HTTP=false`; the initial build failed during route collection because the loaded BFF config was invalid. No environment file or secret was read or modified. `git diff --check` is recorded after the final documentation edits.
- **Files created:** `frontend/components/appointments/CustomerAppointments.tsx`, `frontend/components/appointments/DoctorAppointments.tsx`, `frontend/lib/booking-contract.ts`, `frontend/tests/booking-bff.test.ts`, `frontend/tests/booking-ui.test.ts`.
- **Files modified:** `frontend/app/(patient)/patient/appointments/page.tsx`, `frontend/app/(doctor)/doctor/appointments/page.tsx`, `frontend/app/api/v1/[...path]/route.ts`, `frontend/app/globals.css`, `frontend/lib/api.ts`, `frontend/lib/server-bff.ts`, and `docs/engineering/current-state.md`, `docs/engineering/implementation-roadmap.md`, `docs/engineering/progress.md`, `docs/engineering/requirements-traceability.md`, `docs/engineering/technical-debt.md`.
- No backend source, migrations, database, SQL, environment file, deployment, CI/CD, infrastructure, commit, or push was changed or used. Browser interaction tests and live endpoint probes were not run. V7 remains unapplied/unverified, and existing CUSTOMER registration still creates no patient profile.

## PostgreSQL CI startup diagnostics — 3 December 2026

- **Status:** PARTIALLY COMPLETED; awaiting a GitHub Actions run to verify the diagnostic against the runner failure.
- Updated `backend/scripts/test-postgres-ci.sh` to report the cluster root and selected port, print an existing PostgreSQL startup log to stderr when `pg_ctl start` fails, and return the original nonzero startup status.
- Startup/identity failure still follows the existing guarded cleanup path, which retains the cluster directory when identity is unverified. No PostgreSQL settings, ports, test sequence, environment variables, application code, or CI architecture changed.
- `bash -n backend/scripts/test-postgres-ci.sh` and `git diff --check` passed. No PostgreSQL cluster, Maven tests, or GitHub Actions run was executed for this diagnostic change.

## Stage 3B Next.js staff-provisioning BFF — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED BFF SOURCE AND MOCKED TEST SCOPE.
- Added dedicated same-origin routes for `POST/GET /api/v1/admin/staff-accounts`, `POST /api/v1/admin/staff-accounts/{id}/activation-code`, and `POST /api/v1/auth/activate-staff`.
- ADMIN routes verify the session through `auth/me`, require the returned `ADMIN` role, forward the JWT only as a server-side Bearer header, and preserve Spring as the final authorization authority.
- Added exact staff-path allowlisting, validated create/list/reissue/activation payload fields, strict pagination/status/ID rules, 400/401/403/404/409/429/503 mapping, valid `Retry-After` forwarding, safe network/configuration failures, and `Cache-Control: no-store` on route responses.
- The 33-test focused staff BFF suite passed, and the full frontend Vitest suite passed 101 tests across 4 files.
- TypeScript and ESLint passed. `git diff --check` passed.
- No frontend UI page/component, backend source, database, migration, CI/CD, deployment, or infrastructure was changed. No live service or database was contacted and no commit or push occurred.

## Stage 3B.1 BFF security hardening — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED SOURCE AND MOCKED TEST SCOPE.
- Added strict integer `Retry-After` validation with a maximum of 3600 seconds and omission of invalid values.
- Added bounded streamed byte reads for staff creation and activation, with `Content-Length` prechecks and 413/no-store responses.
- Reissue now rejects unexpected nonempty bodies and does not forward any body.
- Added no-store handling to staff routes and missing no-store cases in the existing CRUD catch-all.
- Added explicit unsupported-method 405 handlers for the new staff routes.
- Focused staff/BFF/CRUD coverage passed 112 tests; the complete frontend Vitest suite passed 120 tests across 4 files.
- TypeScript and `git diff --check` passed. ESLint passed after the final test cleanup.
- No UI, backend, database, migration, deployment, CI/CD, or infrastructure work occurred; no commit or push was created.

## Stage 3B.2 final BFF edge-case corrections — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED SOURCE AND MOCKED TEST SCOPE.
- Stream overflow cancellation failures are isolated; actual accumulated overflow always returns 413/no-store, while genuine stream read failures return 400/no-store.
- Added mocked ReadableStream tests for missing/misleading Content-Length, read failure, cancellation failure, and invalid UTF-8 create/activation bodies.
- Added route-level 429 `Retry-After` tests for valid, zero, negative, decimal, HTTP-date, excessive, and malformed values.
- Added explicit HEAD handlers for staff list/create, reissue, and activation routes.
- Corrected catch-all coverage into separate unsupported-content-type, oversized-body, 503, network-failure, and 204 tests.
- Focused staff/BFF/CRUD suite passed 125 tests. Complete frontend Vitest suite passed 133 tests across 4 files.
- TypeScript, ESLint, and `git diff --check` passed.
- No UI, backend, database, migration, deployment, CI/CD, or infrastructure work occurred; no commit or push was created.

## Stage 3C.2B admin staff creation UI — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED SOURCE AND MOCKED TEST SCOPE.
- Replaced the `/admin/users` placeholder with a DOCTOR/MANAGER staff creation form.
- Added backend-compatible display-name and email validation, role restriction, field-level errors, duplicate-submit prevention, success/error states, and responsive CSS.
- Integrated `apiPost("/admin/staff-accounts", request)` and transient `CreatedStaffAccountResponse.activationCode` display state.
- Added clipboard success/failure feedback, expiry display, dismiss behavior, form reset after success, and 401 redirect handling.
- Added focused staff creation UI tests and retained the existing API foundation tests.
- Focused staff UI/API suites passed 38 tests. Complete frontend Vitest suite passed 171 tests across 6 files.
- TypeScript, ESLint, and `git diff --check` passed.
- No listing, pagination, status filtering, reissue UI, backend, database, migration, deployment, CI/CD, or infrastructure work occurred; no commit or push was created.

## Stage 3C.2C admin staff listing and pagination — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED SOURCE AND MOCKED TEST SCOPE.
- Added server-side staff listing to `/admin/users` using the verified summary fields and `content`, `page`, `size`, `totalElements`, and `totalPages` metadata.
- Added All statuses, PENDING_ACTIVATION, ACTIVE, and DEACTIVATED filters; status changes reset the page to zero. Page size is fixed at 20, and Previous/Next use server metadata without client-side pagination.
- Added loading, empty, safe error, retry, and request-staleness handling. A list 401 clears the creation form's transient state and redirects to `/login`.
- Successful creation refreshes the list without remounting the creation form, preserving its transient activation-code display.
- Focused staff UI suites passed 32 tests; complete frontend Vitest passed 186 tests across 7 files.
- `npx tsc --noEmit --incremental false`, `npm run lint`, and `git diff --check` passed.
- Server-rendered tests cover presentation states and pagination controls; browser interaction, responsive viewport behavior, live API, and database behavior were not tested. No database, service, backend, migration, CI/CD, deployment, or infrastructure operation occurred; no commit or push was created.

## Stage 3C.2D admin activation-code reissue UI — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED FRONTEND SOURCE AND MOCKED TEST SCOPE.
- Added a Reissue action only for valid-ID DOCTOR/MANAGER accounts with `PENDING_ACTIVATION`, with a per-request in-flight guard and disabled actions while processing.
- Added an inline Cancel/Confirm step explaining that reissue invalidates the prior code and that the replacement must be transferred securely and is displayed once.
- Reissue uses the shared `apiPost` with no body and the verified response fields `staffAccountId`, `activationCode`, and `expiresAt`; no BFF, API helper, contract, backend, or public activation changes were made.
- Added a transient replacement-code panel with expiry, Copy, Dismiss, and safe clipboard-failure guidance. The code survives list refresh; page unmount, dismissal, and 401 remove transient state.
- Successful reissue refreshes the list without changing page or status. 404/409 refresh the list; required errors use safe messages, and 401 clears transient codes and redirects to login.
- Focused reissue and staff UI tests passed 49 cases; the complete frontend Vitest suite passed 203 tests across 8 files.
- TypeScript, ESLint, and `git diff --check` passed. Tests use the Node Vitest environment; browser interaction and live backend behavior were not exercised. No service/database/migration/deployment operation occurred; no commit or push was created.

## Stage 3C.2E.1 targeted frontend corrections — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED FRONTEND SOURCE AND NODE-BASED TEST SCOPE.
- Added an account-ID-only lifecycle reducer. A confirmed reissue immediately hides the matching creation-code display; another account's creation code is unaffected. Cancelling before Confirm does not invalidate or hide the code.
- If a confirmed reissue fails, the old matching code remains hidden because the backend may have invalidated it despite the failed response. Success displays the validated replacement and refreshes the list without clearing the replacement.
- A 401 from creation, listing, or reissue clears the creation and replacement code state before redirecting to `/login`.
- Creation success responses are runtime-validated for all required fields and allowed role/status values. Empty, malformed, missing, mistyped, invalid-ID, invalid-role/status, and invalid-date responses fail with a safe message before the form receives a code.
- Listing responses and each staff summary are runtime-validated, including safe IDs, allowed role/status, ISO offset date-times, page/size matching, totals, row bounds, and internally consistent page counts. Invalid payloads use the existing safe list error and Retry state.
- Focused staff create/list/reissue suite passed 93 tests across 3 files; full frontend Vitest suite passed 247 tests across 8 files. `npx tsc --noEmit --incremental false`, `npm run lint`, and `git diff --check` passed.
- Tests use the existing Node Vitest environment, with API mocks, reducer lifecycle coverage, and server-rendered checks; no browser interaction or live backend test was run. No dependency, shared API/contract, BFF, backend, database, migration, CI/CD, deployment, or infrastructure change occurred. No commit or push was created.

## Stage 3C.2G activation-code secret cleanup — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED FRONTEND SOURCE AND NODE-BASED TEST SCOPE.
- `StaffCreateForm` removes the original creation response from its React state when the parent lifecycle reports the confirmed, matching account ID. The associated copy-status message is cleared before the invalidation render commits; unrelated account responses remain untouched.
- Cleanup begins only after Confirm invokes the existing reissue-start callback. Opening or cancelling confirmation does not change lifecycle state. Once confirmed, the old code remains removed after request failure; no replacement is set unless a valid reissue response succeeds.
- Success continues to show the replacement code and refresh the staff list without clearing it. Existing 401 key-remount and lifecycle reset behavior, dismissal, and unmount cleanup remain unchanged.
- Focused command: `npx vitest run tests/staff-create-ui.test.ts tests/staff-list-ui.test.ts tests/staff-reissue-ui.test.ts` — 93 tests passed across 3 files.
- Complete frontend command: `npm test` — 247 tests passed across 8 files. `npx tsc --noEmit --incremental false` passed. `npm run lint` passed. `git diff --check` passed.
- Tests use the configured Node Vitest environment; no browser interaction or live backend behavior was tested. No dependency, shared API/contract, BFF, backend, database, migration, CI/CD, deployment, or infrastructure change occurred. No commit or push was created.

## Stage 2F JWT request-time account and role validation — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED SOURCE AND TEST SCOPE.
- **Validation sequence:** JWT signature/claims/expiry first, canonical role and positive subject parsing second, JTI revocation lookup third, and a narrow PostgreSQL role/account-status projection fourth. Missing, malformed, invalid, revoked, missing-user, inactive, and role-mismatched authentication is rejected generically with HTTP 401 and `Cache-Control: no-store`. Revocation or user lookup `DataAccessException` returns HTTP 503 no-store and stops the filter chain; no replacement JWT is issued.
- **Authority:** Spring Security uses the database role only after the token role exactly matches it and `accountStatus` is ACTIVE. Every bearer-authenticated request performs a fresh repository lookup; no status/role cache or snapshot is used.
- **PostgreSQL evidence:** The final disposable PostgreSQL Stage 2D runner passed V1-V6 migration validation, 9 integration tests, and 193 focused auth/security/provisioning regression tests, all 0 failures/errors/skips. The 9 integration tests include a live projection test that changes PENDING_ACTIVATION to ACTIVE with a role change, then DEACTIVATED, and observes the current database values immediately.
- **Focused evidence:** `JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,AdminStaffAccountControllerTest,StaffActivationControllerTest` passed 77 tests (0 failures/errors/skips). Revocation lookup and current-user lookup outage tests fail closed with 503.
- **Limitations:** HTTP 503 behavior and live role/status changes are verified in unit/disposable-PostgreSQL coverage, not against a shared or production database or a live multi-instance deployment.

## Stage 2D staff account activation — 30 November 2026

- **Status:** COMPLETED FOR THIS STAGE; DATABASE CONCURRENT-PERSISTENCE BEHAVIOR NOT VERIFIED.
- Added public `POST /api/v1/auth/activate-staff` with normalized email lookup, HMAC-based staff identification, persisted activation-code key-version verification, existing password-complexity validation, Strength-12 BCrypt replacement, account activation, code consumption, and transactional audit.
- Activation locks the user row first by email HMAC and then locks the outstanding non-consumed/non-revoked activation-code row for the actual user ID. It rechecks pending status, role, expiry, consumed/revoked state, and HMAC digest within the transaction, using the injectable `Clock`.
- Added `STAFF_ACCOUNT_ACTIVATED` audit writer with the staff account as both actor and target. It does not persist plaintext code, plaintext password, password hash, digest, email, or clinical data.
- No JWT, authentication session, or cookie is created by the endpoint. Success is 204 and all success/error responses set `Cache-Control: no-store`.
- Focused command: `Set-Location backend; .\mvnw.cmd clean '-Dtest=StaffActivationServiceTest,StaffActivationControllerTest,AuthenticationServiceTest,SecurityConfigAuthorizationTest' test` — 80 tests passed (0 failures, 0 errors, 0 skipped). Mocked persistence checks verify lock calls and exception propagation but do not prove PostgreSQL rollback or concurrency behavior.
- No database, migration, application service, frontend/BFF, rate limiter, reissue flow, CI/CD, deployment, or infrastructure work was performed.

## Stage 2C.1 narrow security hardening — 30 November 2026

- **Status:** COMPLETED FOR THIS HARDENING TASK.
- Corrected staff and general user-creation duplicate-email exception handling to recognize only PostgreSQL constraint `users_email_hmac_key`; unrelated 23505 violations remain distinct. Added focused tests for the email-HMAC constraint, an unrelated unique constraint, existing duplicate-email behavior, and activation-code uniqueness.
- Added staff-route `Cache-Control: no-store` handling to Spring Security authentication-entry-point and access-denied responses, plus JWT-filter 401/revocation/unavailable branches. Existing authorization and CSRF/Origin configuration was unchanged.
- Focused command: `Set-Location backend; .\mvnw.cmd clean '-Dtest=AdminStaffAccountControllerTest,AdminStaffAccountServiceTest,UserCreationServiceTest' test` — 45 tests passed (0 failures, 0 errors, 0 skipped). No database, migration, application service, frontend, CI/CD, deployment, or infrastructure work occurred.

## Stage 2C ADMIN staff account creation — 30 November 2026

- **Status:** COMPLETED FOR THIS STAGE; NOT OPERATIONAL FOR REAL STAFF PROVISIONING.
- Added ADMIN-only `POST /api/v1/admin/staff-accounts` for DOCTOR/MANAGER creation and paginated `GET /api/v1/admin/staff-accounts`, with status filtering, server-side pagination, and `Cache-Control: no-store`.
- Creation normalizes email with the existing trim/lowercase convention, persists its existing encrypted/HMAC forms, BCrypt-hashes an independently generated random placeholder password, and sets `PENDING_ACTIVATION`. The IDENTITY-generated user ID is obtained by flushing the initial user insert before encrypting/persisting the display name with that ID as AES-GCM additional authenticated data.
- Generates a separate 32-byte random Base64URL activation code; only its versioned HMAC digest and key version are persisted with a 24-hour expiry. The plaintext is returned only in the no-store creation response. The user selected normalized plaintext email for the authorized ADMIN response; the response DTOs expose no password/hash, activation digest, or key version.
- The user, encrypted display name, activation record, and focused `STAFF_ACCOUNT_CREATED` audit insert share the service's transaction. V2 `audit_logs` has an `INET` IP column; the writer leaves it null because no trusted client-IP source is established.
- Final focused command: `Set-Location backend; .\mvnw.cmd clean '-Dtest=AdminStaffAccountServiceTest,AdminStaffAccountControllerTest,SecurityConfigAuthorizationTest,UserCreationServiceTest,AuthenticationServiceTest' test` — 108 tests passed (0 failures, 0 errors, 0 skipped), including 24 Stage 2C tests and focused auth/creation regression coverage. MVC tests use mock servlet contexts; service tests mock persistence. No existing database was accessed and no migration or runtime application service was started.
- Two preliminary focused attempts exposed test/build issues (a controller response generic mismatch and stale generated classes, then a controller pagination-validation gap and a test mock verification issue); all were corrected before the clean passing run above.
- V1-V6, Stage 1 artifacts, frontend/BFF, rate limiter, activation/reissue flows, CI/CD, deployment, and infrastructure were not changed. Stage 2E rate limiting and remaining security stages are still prerequisites to real operational use.

## Stage 2B cryptographic foundation — 30 November 2026

- **Status:** COMPLETED FOR THIS STAGE; standalone foundation only.
- Added versioned activation-code HMAC-SHA-256 with an active key version, retained-version lookup, a purpose-specific domain separator, fixed 32-byte digests, and a verification API using `MessageDigest.isEqual`.
- Added versioned staff display-name AES-256-GCM using a fresh 12-byte nonce, 128-bit tag, `vN:<base64-nonce>:<base64-ciphertext-and-tag>` envelope, and authenticated data bound to the `users` record ID, `display_name` field, and key version. Decryption rejects malformed envelopes, unknown versions, wrong-user ciphertext, and authentication failures without exposing plaintext or keys.
- Added purpose-separated, versioned rate-limit-scope HMAC-SHA-256 for activation attempts, ADMIN staff creation, and activation reissue. All three new key rings require explicit active versions and independent 32-byte Base64 key files/configuration; startup rejects reused key material across the new key rings and existing email encryption/HMAC keys.
- Extended `run-local.ps1` to load and validate versioned key files and active-version files without printing key contents. Updated local-secret instructions only; no key values were generated or added to source control.
- Added focused synthetic tests for HMAC determinism, input/purpose separation, key-version selection, verification, AES-GCM round-trip/randomization/tampering/user binding/rotation/malformed input, canonical environment-variable binding, and rejection of reused key material. Command: `Set-Location backend; .\mvnw.cmd '-Dtest=ActivationCodeHmacServiceTest,RateLimitScopeHmacServiceTest,StaffDisplayNameEncryptionServiceTest,StaffCryptographyPropertiesTest' test` — 16 tests passed, 0 failures, 0 errors, 0 skipped. The PowerShell parser also accepted `backend/run-local.ps1`.
- The first run after adding the key-reuse assertion failed at test compilation because a package-private synthetic-key helper was referenced from a different test package. The fixture was corrected to generate its own synthetic key, then the same focused command passed as recorded above; no application behavior was involved.
- No staff-account or activation lifecycle, persistence, rate limiter, audit logging, JWT filter, database/migration, frontend/BFF, CI/CD, deployment, hosting, or infrastructure work was included. No database or application service was accessed or started.

## Fresh team onboarding rescan — 30 November 2026

- **Status:** COMPLETED
- Rechecked the clean worktree and current `dev` branch.
- Reconfirmed the current stack, source routes, Flyway migration inventory, JPA mappings, frontend route groups, test locations, protected CI/CD workflow, and existing engineering documents.
- Added [team-onboarding.md](../team-onboarding.md) for cloning, environment setup, local startup, database safety, testing, architecture, and contribution workflow.
- Added [team-work-allocation.md](./team-work-allocation.md) for a one-lead/four-developer partition of remaining backend, frontend, realtime, data, QA, documentation, and review work.
- Added links from the root [README](../../README.md) to both team guides.
- No application, test, database, migration, environment, CI/CD, workflow, infrastructure, or Git history change was made.

## Completed documentation work

- Read-only inspection of backend, frontend, schema/migrations, tests, Maven/npm configuration, CI/deployment configuration, Git state, and maintained Markdown inventory.
- Corrected assignment authority references to the user-selected populated Markdown specification and recorded the user's Section 15 choice over DEP-002 and the DOCX.
- Synchronized current state, architecture, roadmap, technical debt, requirement statuses, database verification context, root/frontend READMEs, and Copilot instructions.
- Reconciled the user-supplied schema-only dump against V1/V2 and `database/schema.sql`; the comparison is structural evidence, not proof of runtime behavior or table data.
- Created this progress log and a decision log; preserved the original assignment files and protected workflow.
- Removed unsupported live-feature/deployment claims and sensitive team/infrastructure details from the root README without changing runtime configuration.
- Noted the tracked `backend/flyway-error.txt` filename; its contents were not inspected because it may contain stack traces or connection details.

## Authentication/security contract approval — 27 November 2026

- **Status:** PARTIALLY COMPLETED; the user approved the architecture with conditions. This records a design decision only, not implementation.
- Updated [authentication-security-contract.md](./authentication-security-contract.md) to distinguish approved decisions, mandatory conditions, and unresolved implementation details.
- Recorded the approval and conditions in [decision-log.md](./decision-log.md); updated the roadmap approval gate. At the time of this approval record, authentication implementation remained NOT STARTED; backend authentication foundations have since been added as described below.
- **Conditions:** inspect actual database records and Flyway migration history before any role mapping/migration; use secure one-time server-side first-ADMIN bootstrap with no hardcoded/default password; keep cookie-authenticated WebSocket handshake provisional until assignment wording and routing compatibility are verified.
- No application source, tests, SQL/migrations, manifests, environment files, CI/CD, hosting, or infrastructure were changed. No database access, application startup, or migration was performed.
- No application tests were run; this was documentation-only work.

## Temporary HTTP demonstration BFF support — 28 November 2026

- Implemented server-only `MEDICHANNEL_BACKEND_URL` validation. Development accepts only the configured loopback URL; production accepts the exact private HTTP URL only when both `MEDICHANNEL_DEMO_HTTP=true` and `AUTH_COOKIE_SECURE=false` are set. Secure production accepts only the allowlisted HTTPS address. Credentials, query/fragment, unexpected base paths, unapproved hosts/ports, and endpoint path escapes are rejected. Backend fetch remains `no-store` with manual redirects.
- Centralized cookie security and names. Secure cookies use `__Host-` names; non-Secure development/demo cookies use the unprefixed names. Session `HttpOnly`, CSRF readability, `SameSite=Lax`, `Path=/`, CSRF/Origin validation, token expiry, backend JWT validation, and revocation behavior remain unchanged.
- Added Vitest route/helper coverage: `npm test` passed 46 tests across 3 files. `npx tsc --noEmit` passed; `npm run lint` passed without warnings. `npm run check` completed successfully, including a production build.
- Dependency audit after upgrading Vitest: `npm audit --omit=dev` reports zero vulnerabilities. The full audit reports 7 moderate development-tree advisories through the existing `typescript-eslint`/`minimatch` chain; no critical advisories remain. Unrelated dependency upgrades were not applied.
- Updated the frontend environment example, READMEs, traceability, current state, roadmap, technical debt, and this log. DEC-012 records the temporary exception; the assignment HTTPS/Secure target remains final.
- No production configuration was applied or verified. CI/CD, Nginx, systemd, AWS, backend, database, migrations, `/ws`, and Git history remain untouched; no commit or push was created.

## Production BFF public-origin validation — 28 November 2026

- Production state-changing requests now require a canonical server-only `MEDICHANNEL_PUBLIC_ORIGIN`. The BFF compares the incoming `Origin` exactly against this configured value; it does not derive trust from request, Host, or forwarded headers. HTTP is accepted only with the existing explicit demo and non-Secure-cookie flags; other production configurations require HTTPS.
- Missing or invalid origin configuration returns 503 without forwarding. Missing, `null`, malformed, or mismatched request origins return 403. CSRF cookie/header double-submit and timing-safe comparison remain mandatory. Development continues to compare against the request URL origin.
- `npm test` passed 68 tests across 3 files; `npx tsc --noEmit`, `npm run lint`, and `npm run build` passed. No live backend or deployment was contacted.
- Source/test changes: `frontend/lib/server-bff.ts`, `frontend/tests/server-bff.test.ts`, and `frontend/tests/auth-routes.test.ts`. Related docs updated: root/frontend READMEs, requirements traceability, current state, implementation roadmap, technical debt, decision log (DEC-013), and this log.
- Production runtime configuration and proxy routing remain unverified. No CI/CD, Nginx, systemd, AWS, backend, database, migration, `/ws`, commit, or push changes were made.

## Request-time protected-layout authentication — 28 November 2026

- Added `await connection()` at the shared `getCurrentUser()` boundary before reading cookies and verifying the backend session. Protected patient, doctor, staff, admin, and auth layouts now await request connection before their authentication-dependent rendering under Cache Components.
- `npm test` passed 68 tests across 3 files; `npx tsc --noEmit`, `npm run lint`, and `npm run build` passed. The build completed prerendering with the protected layouts retaining their Suspense-based partial prerender behavior.
- A local `next start` GET to `/patient/dashboard` returned HTTP 200 without a server error; this smoke check did not assert browser-side redirect behavior.
- Changed `frontend/lib/server-auth.ts` and updated this record and `current-state.md`. No backend or live deployment request was made; no CI/CD, infrastructure, database, migration, commit, or push change was made.

## Database evidence and business-rule decisions — 28 November 2026

- **Evidence provenance:** the user supplied a PostgreSQL schema-only dump and prior local query outputs. The outputs report successful V1/V2 history and zero users at the time queried. Copilot inspected the dump as a file and compared it with source SQL, but did not connect to PostgreSQL or execute SQL.
- Later direct read-only verification of local `medichannel_dev` on 28 November 2026 confirmed V1–V5 success and zero users; details are recorded in the later database-verification section below. The earlier evidence above remains a record of the source and user-supplied evidence available at that point.
- The dump structurally matches the V1/V2 application-table definitions, as documented in [database-verification-report.md](./database-verification-report.md). The schema-only dump contains no application rows and cannot establish current rows in other tables or data in other environments.
- A schema object alone does not establish runtime behavior. Domain workflows and authentication remain NOT STARTED.
- Recorded for future design only: PHYSICAL sessions require a physical room; ONLINE sessions may have `room_id` NULL. BR-04 active statuses are BOOKED, ARRIVED, IN_CONSULTATION; COMPLETED, CANCELLED, NO_SHOW are terminal. Online flow is BOOKED -> IN_CONSULTATION -> COMPLETED; NO_SHOW and cancellation follow the assignment's applicable rules. Do not introduce CONFIRMED.
- These BR decisions authorize documentation/design only and do not themselves authorize V3 or migration execution. The later V3 role-check file creation is separately approved under DEC-006; it was not applied.

## Test and verification record

| Check | Result | Notes |
|---|---|---|
| Backend `BackendApplicationTests.contextLoads` (earlier attempt) | BLOCKED, RESOLVED | An earlier attempt during the bootstrap-runner fix stopped because required `medichannel.security.email-encryption.key` configuration was absent. The bootstrap was disabled and did not execute. Current focused and full verification results are recorded below. |
| Focused environment-isolation and Flyway tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=EmailSecurityPropertiesTest,EmailEncryptionServiceTest,EmailHmacServiceTest,BackendApplicationTests' test` passed 22 tests (0 failures, 0 errors, 0 skipped). Manually created test contexts use `MockEnvironment`; the application context validated all 5 migrations and reported the local schema up to date, so no migration ran. |
| Backend `clean verify` | PASS | `Set-Location backend; .\mvnw.cmd clean verify` passed 148 tests (0 failures, 0 errors, 0 skipped) and completed `BUILD SUCCESS`. |
| Focused ADMIN bootstrap runner/service tests | PASS | `Set-Location backend; .\mvnw.cmd clean '-Dtest=AdminBootstrapRunnerTest,AdminBootstrapServiceTest' test` passed 13 tests (0 failures, 0 errors, 0 skipped); sources and tests were cleanly recompiled. |
| Backend source compilation after User mapping | PASS | `Set-Location backend; .\mvnw.cmd -DskipTests compile` completed successfully; 17 main source files compiled. |
| Focused BCrypt/JWT tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=PasswordEncoderConfigTest,JwtServiceTest' test` passed: 12 tests, 0 failures, 0 errors, 0 skipped. The selected tests use explicit unit-test configurations and do not start the full application context or access PostgreSQL. |
| Focused email HMAC, BCrypt, and JWT tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=EmailHmacServiceTest,PasswordEncoderConfigTest,JwtServiceTest' test` passed: 18 tests, 0 failures, 0 errors, 0 skipped. Tests use synthetic inputs and do not access PostgreSQL. |
| Focused authentication, email HMAC, BCrypt, and JWT tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=AuthenticationServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest,JwtServiceTest' test` passed: 24 tests, 0 failures, 0 errors, 0 skipped. Authentication tests mock the repository/security collaborators and use synthetic data; no PostgreSQL access occurred. |
| Focused lockout, authentication, HMAC, BCrypt, and JWT tests | PASS | `Set-Location backend; .\mvnw.cmd clean '-Dtest=AuthenticationServiceTest,JwtServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest' test` passed: 45 tests, 0 failures, 0 errors, 0 skipped. Includes 25 authentication-service tests; all collaborators are mocked and no PostgreSQL access occurred. |
| Focused JWT, filter, logout, authentication, and authorization tests | PASS | `Set-Location backend; .\mvnw.cmd clean '-Dtest=JwtServiceTest,JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,AuthenticationServiceTest,RevokedTokenServiceTest,EmailHmacServiceTest,PasswordEncoderConfigTest' test` passed: 76 tests, 0 failures, 0 errors, 0 skipped. The MVC test slice ran; no database connection or Flyway execution occurred. |
| Focused AES-256-GCM email encryption, HMAC, JWT, and authentication tests | PASS | `Set-Location backend; .\mvnw.cmd clean '-Dtest=EmailEncryptionServiceTest,EmailHmacServiceTest,JwtServiceTest,AuthenticationServiceTest' test` passed: 54 tests, 0 failures, 0 errors, 0 skipped, including 11 encryption tests. Synthetic key material only; no database connection or persisted-field integration was tested. |
| Initial user-creation test compilation | FAILED, RESOLVED | The first focused test attempt could not compile because Jackson databind is not on the current test classpath. No dependency was added; the JSON-safety test now verifies `@JsonIgnore` on sensitive entity getters. |
| Focused user-creation, encryption, HMAC, JWT, and authentication/security tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=UserCreationServiceTest,EmailEncryptionServiceTest,EmailHmacServiceTest,AuthenticationServiceTest,JwtServiceTest,JwtAuthenticationFilterTest,SecurityConfigAuthorizationTest,PasswordEncoderConfigTest' test` passed: 93 tests, 0 failures, 0 errors, 0 skipped. The new user-creation tests use synthetic keys/emails and a mocked repository; no database operation occurred. |
| Initial BR-10 password policy test run | FAILED, RESOLVED | `Set-Location backend; .\mvnw.cmd '-Dtest=UserCreationServiceTest,AuthenticationServiceTest,SecurityConfigAuthorizationTest,GlobalExceptionHandlerTest' test` reported 4 failures and 5 errors because the shared synthetic creation password did not meet the newly enforced policy. Updated the test fixture to a compliant synthetic password; no product behavior was weakened. |
| Focused BR-10 password policy and authentication validation tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=UserCreationServiceTest,AuthenticationServiceTest,SecurityConfigAuthorizationTest,GlobalExceptionHandlerTest' test` passed: 60 tests, 0 failures, 0 errors, 0 skipped. Covers exact 8-character acceptance, short input, missing letter/digit/symbol, unchanged password whitespace, login without complexity rules, and generic password-policy error response. |
| Focused CUSTOMER registration, password policy, and authentication tests | PASS | `Set-Location backend; .\mvnw.cmd '-Dtest=SecurityConfigAuthorizationTest,AuthenticationServiceTest,UserCreationServiceTest,GlobalExceptionHandlerTest' test` passed: 70 tests, 0 failures, 0 errors, 0 skipped. MVC tests cover unauthenticated registration, fixed CUSTOMER role despite supplied privileged roles, duplicate conflict, invalid/missing fields, safe errors, and existing login behavior. Service/repository behavior is mocked in MVC; no database write was performed. |
| Persistent-lockout PostgreSQL/concurrency verification | PARTIALLY VERIFIED | V4's nullable `locked_until` column is present on local `medichannel_dev`; no PostgreSQL concurrent-login or persistence behavior test ran. |
| JWT revocation PostgreSQL integration/concurrency verification | PARTIALLY VERIFIED | V5's table, columns, and expiry index are present on local `medichannel_dev`; no repository lookup/write or concurrent-logout integration test ran. |
| Frontend unit/browser tests | PARTIALLY VERIFIED | The current audit ran `npm test`: 68 tests passed across 3 files. No browser-flow suite or live-backend frontend test was run. |
| CI backend/frontend jobs | NOT RUN | Workflow configuration was inspected only; no recent workflow result was checked. |
| Supplied schema-only dump vs migration/schema source | COMPLETED | Copilot compared the provided SQL dump file with V1/V2 and `database/schema.sql`; separate direct read-only catalog queries verified V1–V5 on the local target. |
| Copilot direct PostgreSQL inspection | PARTIALLY COMPLETED | Read-only catalog and `information_schema` queries verified local `medichannel_dev`, V1–V5, relevant schema objects, 16 application tables, and zero users. No row contents, other table data, or other environments were inspected. |
| V3 role-check migration static inspection | PASS | Confirmed the file drops and re-adds only `users_role_check`, keeps the existing `role VARCHAR(30) NOT NULL`, and permits only the four approved uppercase values. No migration was executed. |
| Live deployment/HTTPS/WSS/API routing | NOT RUN | No endpoint was contacted. |
| Prior audit `git diff --check` | PASS | Executed after the earlier documentation synchronization; this is historical evidence, not the current proposal check. |
| Prior contract proposal `git diff --check` | PASS | Historical check before this approval update; the current update is checked separately below. |
| Current approval update `git diff --check` | PASS | Run after updating this record; no whitespace errors were reported. |
| Authentication contract source/document consistency | PASS | Reviewed the proposal against current security/CORS/schema/frontend evidence and the assignment; unresolved points remain explicitly marked. |

No failure is claimed for tests that were not run. The focused authentication tests verify service behavior only; they do not verify database persistence, HTTP integration, role authorization, lockout, or assignment acceptance. Do not treat configured CI jobs, schema presence, or generated UI as passing behavior.

## User persistence mapping foundation — 28 November 2026

- Added a JPA `User` entity and `UserRepository` mapped to the existing V2 `public.users` definition. The role remains a plain string; no legacy-to-canonical role mapping, lockout-expiry field, or controller was added in that task.
- The mapping is source-only evidence. No database connection, SQL, Flyway execution, or full application-context startup was used to verify it.
- The focused BCrypt/JWT unit tests and backend compilation are recorded in the test evidence table above. Login and complete authentication remained NOT IMPLEMENTED at that stage.

## Email HMAC lookup foundation — 28 November 2026

- Added a standalone HMAC-SHA256 helper for email lookup. It applies the approved `trim()` and `toLowerCase(Locale.ROOT)` normalization and returns lowercase hexadecimal.
- The dedicated key is read from `medichannel.security.email-hmac.key` or the approved `MEDICCHANNEL_SECURITY_EMAIL_HMAC_KEY` environment variable. No key value is recorded; missing and shorter-than-32-byte UTF-8 keys fail explicitly.
- The helper is used by the credential-verification service for repository lookup. Registration, NIC HMAC, and authorization remain NOT IMPLEMENTED. No database or Flyway access occurred.

## AES-256-GCM email encryption foundation — 28 November 2026

- Implemented `EmailEncryptionService` with Java JCA `AES/GCM/NoPadding`, 256-bit key material, a fresh `SecureRandom` 12-byte nonce per encryption, and a 128-bit authentication tag. The versioned envelope is `v1:<base64-nonce>:<base64-ciphertext-and-tag>`; the `v1:` header is authenticated as additional authenticated data.
- The Base64-encoded key is read from `medichannel.security.email-encryption.key` or `MEDICCHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY`; missing, malformed, and non-32-byte keys fail explicitly. No key value is recorded.
- Focused encryption/HMAC/JWT/authentication tests passed: 54 tests, 0 failures/errors/skips, including round-trip, randomized nonces, wrong keys, tampering, malformed/unsupported envelopes, empty and Unicode plaintext, and configuration validation.
- At this point in the work, before the later user-creation integration recorded below, the cryptographic service was standalone. No entity, HMAC helper, schema, migration, or database was changed/accessed in this milestone.

## Transactional user-creation encryption foundation — 28 November 2026

- Source inspection found no existing user-creation path in main Java code: no `new User(...)` and no `UserRepository.save*` call. Added `UserCreationService` as the reusable transactional path; no endpoint or ADMIN bootstrap was added.
- The service trims and lowercases email using `Locale.ROOT` before both encryption and HMAC, stores only the versioned ciphertext envelope and lowercase HMAC on `User`, hashes the supplied password with the configured `PasswordEncoder`, and preserves the caller-provided role value unchanged.
- Existing HMAC matches are rejected before writing. A concurrent unique-key conflict is translated to a safe duplicate-email exception. Ciphertext, HMAC, and password-hash getters are ignored by JSON serialization.
- Focused user-creation and existing encryption/HMAC/JWT/authentication/security tests passed: 93 tests, 0 failures/errors/skips. Synthetic emails/keys only. Repository behavior was mocked; no database write or PostgreSQL verification occurred.
- The first test compilation attempt failed because Jackson databind is not available in the test classpath. No dependency was added; the test verifies the existing `@JsonIgnore` serialization annotations directly.
- At this checkpoint, before the public registration API was added in the later section below, the foundation had no invoking account flow. Do not claim database contents or existing accounts are encrypted. No login, role mapping, migration, schema, or database change was made in that step.

## BR-10 password complexity validation — 28 November 2026

- At this checkpoint, inspection found no registration or password-change request DTO. `LoginRequest` remained the only authentication request; its password remains `@NotBlank` only and its record constructor does not transform password input. The later registration task introduced an email/password-only request DTO; password-change remains absent.
- `UserCreationService` now enforces at least 8 Unicode code points, one Unicode letter, one digit, and one non-letter/non-digit symbol before hashing or persistence. It does not trim or normalize the password. Invalid input raises a generic password-policy exception; the global handler returns a generic 400 response without echoing the submitted password.
- Focused password-policy and existing authentication/security tests passed: 60 tests, 0 failures/errors/skips. Invalid-length/category cases are rejected; an 8-character compliant password succeeds; login accepts a nonblank legacy-shaped password with no complexity; whitespace in creation passwords is preserved.
- In this password-policy step, no request DTO, registration/password-change endpoint, BCrypt behavior, login authentication, database, schema, migration, or deployment behavior was changed. BR-10 remains partially implemented: NIC, phone, and other profile validation are not implemented.

## Minimum CUSTOMER registration API — 28 November 2026

- Added public `POST /api/v1/auth/register`, accepting required email and password only. The request has no role property; unknown properties such as `role` are ignored, and the controller always invokes `UserCreationService` with `CUSTOMER`.
- Reuses the existing user creation flow for email normalization/encryption/HMAC, password complexity, BCrypt, and duplicate detection. Success returns HTTP 201 with no sensitive account fields; duplicate email returns a generic HTTP 409; invalid password returns a generic HTTP 400. Required email/password and email syntax use existing Bean Validation conventions.
- Focused registration and authentication/security tests passed: 70 tests, 0 failures/errors/skips. Tests use synthetic inputs and a mocked creation service; database-backed registration and frontend integration were not tested.
- Existing login behavior remains unchanged. No doctor/manager registration, ADMIN bootstrap, profile fields, schema/migration, or database operation was added.

## Read-only V1–V5 database verification — 28 November 2026

- Verified the exact target `medichannel_dev` on `localhost:5432` using PostgreSQL catalog and `information_schema` queries in a read-only transaction.
- V1–V5 all reported success. The canonical `users.role` check, nullable `users.locked_until TIMESTAMPTZ`, `revoked_tokens` columns/primary key/expiry index, existing user columns/constraints, and 16 public application tables were present.
- The users table count was zero. No email, password, or other user field values were selected. No write operation or migration was executed during the ADMIN-bootstrap task.

## Secure first-ADMIN bootstrap — 28 November 2026

- Added an `ApplicationRunner` that is disabled unless `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED=true` is set in the process environment. It reads only `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL` and `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD`; missing or invalid configuration fails without echoing values.
- Added a transactional bootstrap service that takes a PostgreSQL transaction-scoped advisory lock, checks for an existing `ADMIN`, and otherwise calls `UserCreationService` with the fixed `ADMIN` role. This serializes simultaneous bootstrap attempts across application instances without a schema change.
- Existing user-creation behavior provides email normalization, AES-256-GCM encryption, HMAC lookup, password-complexity validation, and BCrypt hashing. Public registration remains fixed to `CUSTOMER`.
- Focused command: `Set-Location backend; .\mvnw.cmd '-Dtest=AdminBootstrapRunnerTest,AdminBootstrapServiceTest,UserCreationServiceTest,SecurityConfigAuthorizationTest' test` — 56 tests passed, 0 failures, 0 errors, 0 skipped. The bootstrap/database boundary is unit-tested with mocks; no full backend startup, bootstrap execution, or database operation occurred.
- **Operational constraint:** configure the three variables only through protected server environment injection for a single intended startup; after successful provisioning, set the flag to `false` and remove the credential variables. Never place values in source, application properties, command-line arguments, request data, logs, or documentation.

## ADMIN bootstrap runner Spring injection fix — 28 November 2026

- Fixed Spring instantiation by replacing multiple unannotated constructors with one public constructor requiring `AdminBootstrapService` and `Validator`. No default constructor was added; the environment-only enablement and credential handling remain unchanged.
- Updated the runner test to use a package-private environment seam while production continues to read `System.getenv()`.
- `Set-Location backend; .\mvnw.cmd clean '-Dtest=AdminBootstrapRunnerTest,AdminBootstrapServiceTest' test` passed 13 tests (0 failures, 0 errors, 0 skipped). The initial test attempt exposed a missing closing parenthesis in the adapted test; it was corrected before this clean compile and passing run.
- `BackendApplicationTests.contextLoads` was attempted but could not complete because the required email-encryption property was not configured. Bootstrap remained disabled; no bootstrap or database change was performed.
- Files changed for this fix: `backend/src/main/java/com/medichannel/backend/config/AdminBootstrapRunner.java`, `backend/src/test/java/com/medichannel/backend/config/AdminBootstrapRunnerTest.java`, `docs/engineering/current-state.md`, `docs/engineering/progress.md`, and `docs/engineering/technical-debt.md`. `git diff --check` reported no whitespace errors.

## Canonical role-check migration — 28 November 2026

- Created `backend/src/main/resources/db/migration/V3__enforce_canonical_user_roles.sql` under explicit user approval. It replaces only `users_role_check` with a case-sensitive check permitting `ADMIN`, `CUSTOMER`, `DOCTOR`, and `MANAGER`; `role VARCHAR(30) NOT NULL` is unchanged.
- **Created, not applied.** No Flyway command, database connection, SQL execution, or data change occurred. Do not claim the database has been updated.
- Applying V3 will fail if existing rows contain legacy lowercase or other disallowed values. The user-reported zero-row output is historical and does not establish current or other-environment data. Inspect the exact target's rows and migration history and plan application compatibility/recovery before any separately authorized execution. No automatic role mapping is approved.

## Login credential-verification foundation — 28 November 2026

- Added a validated login request DTO and an authentication service that HMACs the supplied email, looks up the user, checks the BCrypt password and active/locked state, and uses the same generic invalid-credentials error for rejected accounts.
- The service returns only the user ID. It does not issue JWTs, map legacy roles, change login counters, or implement the five-failure/15-minute lockout.
- Focused tests mock the repository and security collaborators; results are recorded in the test evidence table. No controller, frontend integration, database access, or Flyway execution occurred.

## Persistent login lockout — 28 November 2026

- Implemented the approved five-failure/15-minute lockout in `AuthenticationService`: failed attempts increment once; reaching five sets `locked` and `locked_until`; a lock is active until its exact expiry; expired locks reset before password verification; successful authentication clears lockout state. Unknown users use the dummy BCrypt check without a user write, inactive users do not increment, and legacy `locked=true` rows with no expiry remain locked.
- `UserRepository` adds a pessimistic-write lookup by email HMAC, used within the service's write transaction. `User.lockedUntil` maps nullable `locked_until` as `OffsetDateTime`; failed-credential exceptions are configured not to roll back the attempt update.
- Created `backend/src/main/resources/db/migration/V4__add_user_locked_until.sql`, which adds only `public.users.locked_until TIMESTAMPTZ NULL`. **V4 is CREATED, NOT APPLIED.** No database, SQL, or Flyway operation was performed. The supplied schema evidence reports no such column, so application/JPA compatibility remains unverified until separately authorized migration and target verification.
- Focused test command and 45-pass result are recorded above. Tests use synthetic inputs and mocked persistence; no true concurrent PostgreSQL behavior was tested. The lockout implementation is not production-ready until V4 is separately applied and verified.

## JWT logout and token revocation — 28 November 2026

- Every newly issued RS256 token now has a cryptographically random `jti`; token validation rejects missing, blank, or overlength IDs while retaining issuer, audience, subject, role, issued-at, and expiry validation.
- The JWT filter preserves the existing `Long` principal and stores only validated `jti`/expiry metadata in authentication details. It checks revocation on every accepted Bearer request before setting the security context; a revoked token receives 401 and a revocation-store data-access failure fails closed with a generic 503.
- `POST /api/v1/auth/logout` requires authentication, obtains the current token's `jti` and expiry from filter-validated details, and returns 204 after revoking that token. Replays are denied by the filter after revocation; the repository uses an idempotent `ON CONFLICT DO NOTHING` insert for duplicate revocation attempts.
- Created `backend/src/main/resources/db/migration/V5__create_revoked_tokens.sql` for `public.revoked_tokens(jti, revoked_at, expires_at)` and an `expires_at` index for future cleanup. **V5 is CREATED, NOT APPLIED.** No database connection, SQL, or Flyway execution occurred. No raw JWT is persisted.
- The focused suite passed 76 tests as recorded above. There was no PostgreSQL integration/concurrency test, so transaction behavior, the native insert, lookup availability, and schema compatibility remain unverified. Logout/revocation is not production-ready until V4 and V5 are applied and PostgreSQL integration is verified.
- No cleanup scheduler was added. A later reviewed maintenance task can remove records with `expires_at <= CURRENT_TIMESTAMP`; expired JWTs remain invalid because JWT expiry is checked before revocation lookup.

## Local authentication integration — 28 November 2026

- `BackendApplicationTests` supplies synthetic email-encryption, email-HMAC, and JWT test properties while using the globally enabled Flyway configuration. The focused and full verification passed against local `medichannel_dev`; Flyway validated 5 migrations and reported the schema up to date, so no migration ran.
- Started Spring Boot locally with generated temporary in-process AES-256, HMAC, and RSA keys. Verified Flyway reports schema version 5 and `/api/v1/health` plus `/api/v1/db-health` return HTTP 200.
- Verified the Next.js BFF with synthetic `@example.invalid` accounts: registration 201, login 200 with the CUSTOMER role, `/me` 200, logout 204, and direct Bearer `/me` rejection after logout (401). Database-backed registration and login therefore now have real local verification with synthetic data.
- Verified 144 focused backend tests with zero failures/errors/skips.
- Verified `npm run check` for frontend lint and production build.
- Added `.env.example`, `frontend/.env.local.example`, and backend/frontend local-start documentation. Added environment-gated local cookie names and non-Secure flags for plain-HTTP development while retaining `__Host-` and Secure production cookies.
- Temporary generated key files were removed after runtime verification. No migration, schema edit, production infrastructure, CI/CD workflow, secret value, commit, or push was created.
- Remaining work: frontend browser test automation, account-deactivation enforcement in each request, real role/ownership/domain APIs, password-change/NIC/phone flows, and remaining 30-case evidence.

## Backend test configuration fixes — 28 November 2026

- Isolated manually created `AnnotationConfigApplicationContext` instances in the email-security property/service tests with `MockEnvironment`, preventing host environment variables and JVM system properties from overriding synthetic values.
- Updated the service binding tests to exercise the canonical `MEDICHANNEL_...` environment names. Canonical and legacy alias mapping assertions remain covered separately by `EmailSecurityPropertiesTest`; missing-key tests now refresh with an empty isolated environment.
- Removed the test-only Flyway disable from `BackendApplicationTests`. `application.properties` already had `spring.flyway.enabled=true`, with Hibernate `ddl-auto=validate` and the existing migration locations preserved, so it required no source change.
- Focused verification passed 22 tests; `.\mvnw.cmd clean verify` passed 148 tests with zero failures/errors/skips. The local database was already at migration version 5; Flyway reported it up to date and applied no migrations.
- No migration files, database records, CI/CD, deployment, infrastructure, production security code, or cryptographic algorithms were changed.

## Pending and blocked work

- **COMPLETED LOCALLY / NOT VERIFIED ELSEWHERE:** Read-only inspection verified V1–V5 and the relevant schema on `medichannel_dev` at `localhost:5432`. Other environments remain unverified; no further migration execution is authorized by this task.
- **BLOCKED:** Apply and verify the separately managed systemd runtime environment and Nginx `/api/` routing before claiming the HTTP demonstration works in production. WebSocket hand-off and the bootstrap's database execution remain outstanding.
- **IN PROGRESS:** Complete authentication hardening and database verification; then implement domain ownership/privacy, integrate user creation with an approved account flow, extend encryption to approved fields, and implement booking rules, STOMP, and connected role workflows.
- **NOT STARTED:** Create and execute the assignment's 30+ test cases and required external delivery materials.

See the [roadmap](./implementation-roadmap.md) for dependencies and the [technical-debt register](./technical-debt.md) for risks.

## Modified files

Documentation modified or created by the audit:

- `.github/copilot-instructions.md`
- `README.md`
- `docs/engineering/architecture.md`
- `docs/engineering/current-state.md`
- `docs/engineering/implementation-roadmap.md`
- `docs/engineering/technical-debt.md`
- `docs/engineering/requirements-traceability.md`
- `docs/engineering/database-verification-report.md`
- `docs/engineering/decision-log.md` (created)
- `docs/engineering/progress.md` (created)
- `frontend/README.md`

The worktree already contained an edited `.github/copilot-instructions.md` and an untracked `database-verification-report.md` from earlier user-authorized work; both were preserved and integrated. No changes were made to application source, tests, SQL/migrations, package manifests, environment files, assignment sources, generated `frontend/AGENTS.md`, CI workflows, hosting, or infrastructure. Nothing was committed or pushed.

### Files changed for the authentication/security contract proposal

- `docs/engineering/authentication-security-contract.md` — created as a proposed contract.
- `docs/engineering/progress.md` — recorded proposal status and verification boundaries.
- `docs/engineering/decision-log.md` — added DEC-004 as proposed and not approved.
- `docs/engineering/implementation-roadmap.md` — marked contract approval IN PROGRESS; implementation remains NOT STARTED.

### Files changed to record conditional approval

- `docs/engineering/authentication-security-contract.md` — records APPROVED WITH CONDITIONS, approved decisions, mandatory conditions, and unresolved details.
- `docs/engineering/progress.md` — records conditional approval; authentication implementation remains NOT STARTED.
- `docs/engineering/decision-log.md` — updates DEC-004 to APPROVED WITH CONDITIONS.
- `docs/engineering/implementation-roadmap.md` — marks contract approval PARTIALLY COMPLETED; implementation remains NOT STARTED.

## Next prerequisite (not started)

Before any role mapping or migration in another environment, obtain approved evidence for that exact database covering actual account rows and Flyway history. Local `medichannel_dev` was separately verified read-only at V1-V5 with zero users at query time; this does not authorize mapping, migration, or deployment elsewhere. Separate implementation/migration authorization remains required.

## Assignment-wide compliance audit — 28 November 2026

- Compared the selected populated Markdown assignment with current frontend/backend source, tests, SQL/migrations, engineering documentation, checked-in CI, and recorded local database evidence. The Markdown assignment remains the authority; the original DOCX and the DEP-002/Section 15 conflict are preserved and DEC-001 remains the selected decision.
- Audited 58 tracked requirements: 0 COMPLETED AND VERIFIED, 17 PARTIALLY IMPLEMENTED, 33 NOT IMPLEMENTED, and 8 BLOCKED. The detailed row evidence and criteria remain in `requirements-traceability.md`.
- Corrected stale claims about frontend auth wiring, Spring Security, JPA mappings, migration state, local database verification, and test availability in the maintained project docs. Created `docs/project-audit-and-assignment-status.md`; it is not the assignment's 4,000-6,000-word submission report.
- `npm test` run during this audit passed 68 tests across 3 files. Backend Maven tests were not run during this documentation audit; the prior recorded `.\mvnw.cmd clean verify` result is 148 passed, 0 failures, 0 errors, 0 skipped. No database or live infrastructure was accessed during this audit.
- Git history was inspected read-only: 65 commits reachable from local HEAD, 55 non-merge commits, and two recorded author identities. This does not certify meaningfulness, PR compliance, required group contribution, or secret-free history. No GitHub PR/branch-protection data or full secret scan was checked.
- No application source, tests, dependency manifests, migrations, runtime environment files, assignment sources, CI/CD workflows, deployment scripts, infrastructure, database records, or Git history were modified. No commit or push was made.
- Immediate next task: obtain a written course/maintainer decision on group-size/commit expectations and the Section 15 target versus protected deployment workflow, then authorize one first domain vertical-slice contract. Do not invent an API path or schema change before that approval.

## Developer onboarding documentation — 30 November 2026

- Updated the root README, backend/frontend READMEs, and team onboarding guide to reflect current source behavior, PostgreSQL 18 as the CI-matched development baseline (not a minimum), Windows PowerShell setup, the existing backend launcher, Flyway startup behavior, role provisioning limits, and the `dev`/`develop` branch mismatch.
- Added local secrets/key-generation and deployment overview guides. Preserved the four original key-generation instruction files and the existing deployment/assignment documentation.
- Updated the project audit with a dated correction for the removed `frontend/.env.local.example` reference and documented the unresolved JWT environment-variable binding spelling. Updated Copilot instructions to distinguish implemented authentication from still-missing healthcare ownership, privacy, and WebSocket features.
- Documentation-only work: no application source, tests, environment files, keys, database, migrations, CI/CD, deployment configuration, infrastructure, production settings, or Git history were changed. No services or databases were started or accessed. `git diff --check` passed; 113 internal Markdown links/anchors were checked with zero broken targets; PowerShell snippets parsed successfully without execution; secret-pattern checks found no private-key blocks or populated backend secret assignments. Tests/builds were not run.

## Role-based team task contracts — 30 November 2026

- **Status:** COMPLETED as a planning/documentation deliverable only; no implementation task status changed.
- Added the role-based master allocation and Team Lead, DOCTOR, MANAGER and ADMIN task contracts. Updated the existing CUSTOMER contract only to clarify Developer 1 ownership and shared booking/STOMP boundaries. The master allocation is now the source of truth for current role ownership; the older engineering team allocation was preserved unchanged.
- Updated the implementation roadmap's ownership reference to point to the master allocation. No current implementation-state claim was changed.
- Source inspection confirmed the backend health/auth/CRUD-only foundation, V1–V5 migration inventory, schema-only domain tables, placeholder/static role pages, limited BFF allowlist, and absence of healthcare/STOMP behavior. Unknown API, schema, payment and STOMP decisions remain explicit blockers.
- Verification: 7 Markdown files were checked for internal links/anchors, task-register coverage and trailing whitespace; all 44 task IDs appeared once in role contracts and once in the master register. `git diff --check` and final Git status are recorded in the task completion report. Application tests/builds, database access, services, migrations and deployment were not run.
- Files created: `docs/team-tasks/master-team-task-allocation.md`, `team-lead-task-contracts.md`, `doctor-task-contracts.md`, `manager-task-contracts.md`, `admin-task-contracts.md`. Files modified: `docs/team-tasks/customer-task-contracts.md`, `docs/engineering/implementation-roadmap.md`, and this progress log.

## Stage 2A account-status foundation — 30 November 2026

- **Status:** COMPLETED for the authorized account-status foundation only. Stage 2B and staff provisioning remain NOT STARTED.
- Added `AccountStatus` values `PENDING_ACTIVATION`, `ACTIVE`, and `DEACTIVATED`. `User` maps `account_status` with string enum storage and no longer maps legacy `active`; the V6 database trigger remains the compatibility mechanism.
- User creation explicitly sets `ACTIVE`, preserving public CUSTOMER registration and first-ADMIN bootstrap. Login continues its dummy BCrypt check and rejects non-ACTIVE accounts with the existing generic credential error before lockout mutation or JWT issuance.
- Added narrow status projections by user ID and email HMAC. No JWT filter behavior was changed.
- Verification: `Set-Location backend; .\mvnw.cmd '-Dtest=UserCreationServiceTest,AdminBootstrapServiceTest,AuthenticationServiceTest,SecurityConfigAuthorizationTest' test` passed 90 tests (0 failures, 0 errors, 0 skipped). The tests use mocked persistence/MVC slices; no database or external service was accessed. Maven emitted private-feed metadata 401 warnings, but the selected tests completed successfully.
- Files modified: `backend/src/main/java/com/medichannel/backend/entity/AccountStatus.java` (created); `User.java`, `UserRepository.java`, `UserCreationService.java`, `AuthenticationService.java`; `UserCreationServiceTest.java`, `AdminBootstrapServiceTest.java`, `AuthenticationServiceTest.java`; and relevant engineering status/decision documentation.
- Preserved all four untracked Stage 1 files. No migrations, application properties, JWT filter, frontend/BFF, CI/CD, deployment, services, database, commit, or push were changed or used.

## Stage 2D.1 disposable PostgreSQL verification — 30 November 2026

- **Status:** COMPLETED for the authorized test-only scope.
- **Isolation evidence before any migration/test:** The runner created a new PostgreSQL 18 cluster and database, bound the server to `127.0.0.1`, dynamically selected port `56438`, and verified database `medichannel_stage2d_727a9b4ba891`, the cluster's unique temporary data directory, and zero public tables. The Java test preflights independently checked database, host, port, server major version, and data directory. No connection was made to `medichannel_dev`, another existing database, shared services, or production.
- **V6 migration/compatibility:** Flyway applied V1–V5 to the empty test database, seeded only synthetic legacy rows, then applied and validated V6. Assertions verified legacy active/inactive/omitted values backfill to `ACTIVE`/`DEACTIVATED` as expected and preserve existing fields. The compatibility SQL passed legacy/new-field synchronization and inconsistency checks; pending staff, activation-code foreign keys/checks/uniqueness, and required activation/rate-limit indexes were exercised.
- **Activation/integration:** Eight PostgreSQL `@SpringBootTest` cases passed, covering successful activation and post-activation staff login, no persisted plaintext email/display name/activation code, no token/session/cookie, pending staff login rejection, CUSTOMER authentication, database-backed two-request concurrency, and transaction rollback after password update, status/code consumption, and audit insertion. The concurrency test observed both independent requests blocked on the same user-row lock before release; exactly one returned 204 and one returned generic 400, with one active account, consumed code, and activation audit record.
- **Regression:** The focused related authentication, authorization, provisioning, cryptography, and JWT regression selection passed 176 cases, including CUSTOMER authentication and ADMIN/MANAGER permission checks. These tests do not establish the remaining assignment healthcare workflows or 30-case matrix.
- **Exact verification:** `Set-Location backend; .\mvnw.cmd clean test-compile` passed. `& '.\backend\scripts\test-stage2d-postgres.ps1'` exited 0; its three Maven test batches reported 1 migration test, 8 PostgreSQL integration tests, and 176 regression tests, all with 0 failures, 0 errors, and 0 skipped. Surefire reports totalled 185 test executions. PowerShell parser validation and `git diff --check` passed.
- **Cleanup:** The runner verified zero connections before shutdown, stopped the temporary server, and removed its unique temporary data directory. A follow-up check found no PostgreSQL process referencing that cluster path and no matching temporary directory.
- **Files created/modified:** Created `backend/scripts/test-stage2d-postgres.ps1`, `backend/src/test/java/com/medichannel/backend/StaffActivationPostgresMigrationTest.java`, and `docs/engineering/runtime-validation-report.md`. Extended `backend/src/test/java/com/medichannel/backend/StaffActivationPostgresIntegrationTest.java`. Updated the current-state, progress, roadmap, decision-log, and technical-debt engineering records. No production source, migration, fixture, application properties, workflow, deployment, or hosting configuration changed. No commit or push was made.
- **Limitations:** The results are scoped to this disposable PostgreSQL 18 cluster. Existing local, shared, and production databases; live deployment; frontend browser behavior; WebSocket behavior; and unrelated healthcare acceptance criteria remain unverified.

## Stage 2E PostgreSQL rate limiting — 1 December 2026

- **Status:** COMPLETED FOR THE AUTHORIZED SOURCE AND DISPOSABLE-TEST SCOPE; NOT DEPLOYED.
- **Policies:** Activation: 10 attempts per 15 minutes by canonicalized socket-peer IP; ADMIN staff creation: 5 per hour by ADMIN ID plus HMAC of normalized target email; code reissue: 5 per hour by ADMIN ID plus target account ID. The activation interceptor runs before JSON/body validation, so malformed and bean-validation-rejected POSTs are also counted. `X-Forwarded-For` and other forwarded headers are not trusted.
- **Persistence/security:** Reused the V6 `staff_activation_rate_limits` table without changing migrations. PostgreSQL atomic upserts use epoch-aligned database-time windows, saturate at limit+1, and persist the key version plus purpose-separated HMAC digest only. Counter increments execute in `REQUIRES_NEW`, commit before protected business work, and remain counted after business rollback. Failures return 503 without executing the protected operation; exceeded limits return 429 with `Retry-After`; relevant responses set `Cache-Control: no-store`.
- **Reissue/cleanup:** Added ADMIN-only `POST /api/v1/admin/staff-accounts/{id}/activation-code`; it counts the ADMIN/target scope, locks the user before the activation-code row, revokes the existing outstanding code, issues one replacement only for eligible pending DOCTOR/MANAGER accounts, and records a non-sensitive audit. Added callable cleanup with `FOR UPDATE SKIP LOCKED`, limited to 1,000 expired rows per execution; intentionally no scheduler.
- **PostgreSQL evidence:** `& .\\backend\\scripts\\test-stage2e-postgres.ps1` passed 11 tests (0 failures/errors/skips) against fresh PostgreSQL 18.6 at `127.0.0.1:63196`, database `medichannel_stage2e_d82e39bbcf72`; the runner verified the unique temporary data directory and zero public tables before Flyway, applied V1-V6, verified zero test connections, stopped PostgreSQL, and removed the cluster. Coverage includes thresholds, saturation, expiry, malformed activation requests, concurrent atomic increments, independent scopes, HMAC privacy, counter persistence after business rollback, fail-closed storage failure, cleanup bounds, endpoint behavior, and activation/reissue lock ordering.
- **Regression evidence:** The final `& .\\backend\\scripts\\test-stage2d-postgres.ps1` run passed 1 migration test, 8 activation PostgreSQL tests, and 186 focused auth/security/provisioning tests (195 executions total; 0 failures/errors/skips). The focused `StaffActivationControllerTest,SecurityConfigAuthorizationTest` command separately passed 45 tests. A transient regression attempt before the MVC test-slice wiring was adjusted failed with 55 context-load errors; the cause was missing test-slice rate-limiter beans, not application runtime behavior. The adjusted configuration and final full regression runner passed.
- **Operational limitations:** Proxy topology is unverified; behind a proxy, the socket peer may identify the proxy and group clients unless a verified trusted-proxy arrangement supplies the peer. Keep every application instance on the same active rate-limit key version; coordinate rotations across all instances at a UTC hour boundary (shared by 15-minute and hourly windows) and avoid mixed-version traffic to prevent splitting active counters. Cleanup is callable but unscheduled; an operator must approve and configure bounded invocation later. Unsupported HTTP methods are not counted. No live database, CI/CD, deployment, workflow, hosting, infrastructure, commit, or push was accessed or changed.
- **Files and report:** Source, tests, and runner changes are detailed in the [Stage 2E verification report](./rate-limit-verification-report.md). No migration was created or modified.
- **Security review:** The bounded review of Stage 2E changes found no actionable security vulnerabilities.

## Top-bar notification icon — 3 December 2026

- Replaced the unrelated club glyph in the shared dashboard header with an inline outline bell SVG marked decorative for assistive technology. Preserved the “Notifications” accessible label, static dot, styling/layout, and existing behavior; no notification delivery or interaction was added.
- Added a server-rendered UI test for the bell's decorative semantics, accessible label, and retained dot. `Set-Location frontend; npm run test -- tests/header-notification-ui.test.ts` passed: 1 test, 0 failures. `npx eslint components/navigation/Header.tsx tests/header-notification-ui.test.ts`, `npx tsc --noEmit`, and `git diff --check` passed.
- Files changed: `frontend/components/navigation/Header.tsx`, `frontend/tests/header-notification-ui.test.ts`, `docs/engineering/current-state.md`, and `docs/engineering/progress.md`. No notification API, backend, database, or deployment behavior was changed.
