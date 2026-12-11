# MediChannel Manager & Real-Time Test Evidence Matrix

**Last updated:** 10 December 2026
**Scope:** Manager Portal (`MN-01`–`MN-04`, `FR-018`/`FR-14`, `FR-019`/`FR-15`), Real-Time STOMP/WebSockets & Notifications (`FR-016`, `RT-01`, `RT-02`, `RT-04`, `RT-SEC`), Business Rules (`BR-01`–`BR-11`), RBAC (`ROLE_MANAGER`, `NotificationController`), and Privacy Boundaries (`PRIV-001` / `FR-021`).
**Execution Note:** All automated JUnit 5 / Mockito / `@WebMvcTest` test cases below are checked into `backend/src/test/java/`. Because this documentation and frontend/realtime pass prohibited terminal execution, Maven (`.\mvnw.cmd test`), PostgreSQL integration, and browser E2E verification commands are documented below for local and CI execution.

## Automated Test Suites Referenced

- [ManagerCatalogAndSessionSecurityTest.java](../../backend/src/test/java/com/medichannel/backend/config/ManagerCatalogAndSessionSecurityTest.java)
- [ManagerReceptionAndReportSecurityTest.java](../../backend/src/test/java/com/medichannel/backend/config/ManagerReceptionAndReportSecurityTest.java)
- [ManagerNoticeAndFeedbackSecurityTest.java](../../backend/src/test/java/com/medichannel/backend/config/ManagerNoticeAndFeedbackSecurityTest.java)
- [NotificationControllerSecurityTest.java](../../backend/src/test/java/com/medichannel/backend/config/NotificationControllerSecurityTest.java)
- [ManagerMasterDataServiceTest.java](../../backend/src/test/java/com/medichannel/backend/service/ManagerMasterDataServiceTest.java)
- [ManagerSessionServiceTest.java](../../backend/src/test/java/com/medichannel/backend/service/ManagerSessionServiceTest.java)
- [ManagerReceptionServiceTest.java](../../backend/src/test/java/com/medichannel/backend/service/ManagerReceptionServiceTest.java)
- [ManagerReportServiceTest.java](../../backend/src/test/java/com/medichannel/backend/service/ManagerReportServiceTest.java)
- [ManagerNoticeAndFeedbackServiceTest.java](../../backend/src/test/java/com/medichannel/backend/service/ManagerNoticeAndFeedbackServiceTest.java)
- [RealtimeNotificationAndWebSocketTest.java](../../backend/src/test/java/com/medichannel/backend/RealtimeNotificationAndWebSocketTest.java)

---

## 32-Case Test Evidence Matrix

### 1. RBAC, Auth & `Cache-Control: no-store`

| Case ID | Requirement / Rule | Test Scenario & Steps | Expected Outcome | Source Evidence / Verification | Status |
|---|---|---|---|---|---|
| TC-01 | `SEC-07`, `TR-03` | Send unauthenticated `GET`/`POST`/`PATCH`/`DELETE` requests to `/api/v1/manager/rooms`, `/doctors`, `/sessions`, `/appointments`, `/reports/**`, `/notices`, and `/feedback`. | HTTP `401 Unauthorized` with `Cache-Control: no-store` header and zero service invocations. | `ManagerCatalogAndSessionSecurityTest`, `ManagerReceptionAndReportSecurityTest`, `ManagerNoticeAndFeedbackSecurityTest` | Implemented (awaiting Maven run) |
| TC-02 | `SEC-07`, `FR-12`–`FR-15` | Call `/api/v1/manager/**` routes using valid active JWTs for `CUSTOMER`, `DOCTOR`, and `ADMIN`. | HTTP `403 Forbidden` with `Cache-Control: no-store` header across all manager controllers. | `ManagerCatalogAndSessionSecurityTest`, `ManagerReceptionAndReportSecurityTest`, `ManagerNoticeAndFeedbackSecurityTest` | Implemented (awaiting Maven run) |
| TC-03 | `SEC-07`, `TR-05` | Call `/api/v1/manager/**` routes using a valid active `ROLE_MANAGER` JWT. | HTTP `200`/`201` with `Cache-Control: no-store` header and expected paginated/object JSON. | `ManagerCatalogAndSessionSecurityTest`, `ManagerReceptionAndReportSecurityTest`, `ManagerNoticeAndFeedbackSecurityTest` | Implemented (awaiting Maven run) |
| TC-04 | `FR-016`, `SEC-07` | Call `/api/v1/notifications`, `/unread-count`, `/{id}/read`, `/read-all` without a token, then with `CUSTOMER` user `42` targeting owned `id=15` vs foreign `id=999`. | Unauthenticated returns `401` (`no-store`); authenticated reads/acknowledges only user `42` notifications and returns `404` for foreign/missing ID `999`. | `NotificationControllerSecurityTest`, `NotificationService` (`findByIdAndUserId`) | Implemented (awaiting Maven run) |
| TC-05 | `SEC-06`, `RT-SEC` | Send cross-origin state-changing request or non-manager session cookie through Next.js `/api/v1/manager/**` BFF route. | Requests without matching CSRF cookie/header or valid `Origin` return `403`; non-manager sessions fail `requireManagerSession()`. | `frontend/lib/server-bff.ts`, `frontend/app/api/v1/[...path]/route.ts` | Source verified (awaiting Vitest/live run) |

### 2. MN-01 Master Data & Entity Constraints (`BR-11`)

| Case ID | Requirement / Rule | Test Scenario & Steps | Expected Outcome | Source Evidence / Verification | Status |
|---|---|---|---|---|---|
| TC-06 | `MN-01`, `FR-12`, `BR-11` | Create specialisation with trimmed `name`; attempt duplicate name (different case); toggle `active` status `false`. | Duplicate rejects with `409 ResourceConflictException` (`fieldErrors.name`); status updates via `active` flag without row deletion. | `ManagerSpecialisationService`, `ManagerSpecialisationController` | Implemented (awaiting Maven run) |
| TC-07 | `MN-01`, `FR-12`, `BR-11` | Create physical room `R-101`; attempt duplicate `roomNumber` (`r-101`); update room location and deactivate/reactivate status. | Duplicate room rejects with `409 Conflict` (`fieldErrors.roomNumber`); update/status toggle preserves row history. | `ManagerRoomService`, `ManagerMasterDataServiceTest` | Implemented (awaiting Maven run) |
| TC-08 | `MN-01`, `PRIV-001` | Fetch `GET /api/v1/manager/doctors/eligible-users` with unlinked `ACTIVE`/`PENDING_ACTIVATION` `DOCTOR` accounts. | Returns only unlinked `DOCTOR` user IDs, `accountStatus`, and decrypted `displayName`; excludes password hashes, email ciphertext/HMAC, and activation codes. | `ManagerDoctorService`, `ManagerMasterDataServiceTest` | Implemented (awaiting Maven run) |
| TC-09 | `MN-01`, `BR-11` | Create doctor profile with inactive `specialisationId`, already-linked `userId`, or duplicate `slmcNumber`. | Inactive specialisation throws `400 InvalidRequestException`; linked user or duplicate SLMC throws `409 ResourceConflictException` with targeted `fieldErrors`. | `ManagerDoctorService`, `ManagerMasterDataServiceTest` | Implemented (awaiting Maven run) |

### 3. MN-02 Sessions, Overlaps (`BR-02`), Delays (`BR-06`), & Cancellations

| Case ID | Requirement / Rule | Test Scenario & Steps | Expected Outcome | Source Evidence / Verification | Status |
|---|---|---|---|---|---|
| TC-10 | `MN-02`, `BR-01`, `BR-11` | Create session with `PHYSICAL` mode missing `roomId`, `endTime <= startTime`, or past `sessionDate` (`Asia/Colombo`), vs valid `ONLINE` session with `roomId=null`. | Invalid time/past date/missing physical room fail `400 InvalidRequestException`; `ONLINE` with `roomId=null` succeeds with `SCHEDULED` status and NUMERIC LKR fee. | `ManagerSessionService`, `ManagerSessionServiceTest` | Implemented (awaiting Maven run) |
| TC-11 | `MN-02`, `BR-02` | Create or update session whose time window intersects an existing non-cancelled session for the same `doctorId` or `roomId`; then retry against a `CANCELLED` slot. | Overlapping active sessions throw `409 ResourceConflictException`; cancelled slots do not block creation. | `SessionRepository`, `ManagerSessionService`, `ManagerSessionServiceTest` | Implemented (awaiting Maven run) |
| TC-12 | `MN-02`, `BR-03` | Update session setting `maxPatients` below existing active `bookedCount`. | Rejected with `409 ResourceConflictException` (`fieldErrors.maxPatients`). | `ManagerSessionService`, `ManagerSessionServiceTest` | Implemented (awaiting Maven run) |
| TC-13 | `MN-02`, `BR-06`, `FR-016` | Call `PATCH /api/v1/manager/sessions/{id}/delay` with `delayMinutes=20` on an active session holding appointments `#1` and `#2`. | Updates `delayMinutes`, keeps valid V7 session status, writes `SESSION_DELAYED` `AuditLog`, and computes `BR-06` updated slot times (`09:20`, `09:35`). | `ManagerSessionServiceTest`, `RealtimeNotificationAndWebSocketTest` | Implemented (awaiting Maven run) |
| TC-14 | `MN-02`, `BR-07`, `FR-016` | Call `PATCH /api/v1/manager/sessions/{id}/cancel` with optional reason on a session holding active appointments. | Session and active appointments transition to `CANCELLED`, permanent appointment numbers remain consumed, `SESSION_CANCELLED` `AuditLog` is written, and cancellation returns `bookedCount=0`. | `ManagerSessionServiceTest`, `RealtimeNotificationAndWebSocketTest` | Implemented (awaiting Maven run) |

### 4. MN-03 Reception Operations & `PRIV-001` Boundaries

| Case ID | Requirement / Rule | Test Scenario & Steps | Expected Outcome | Source Evidence / Verification | Status |
|---|---|---|---|---|---|
| TC-15 | `MN-03`, `PRIV-001`, `BR-11` | Call `GET /api/v1/manager/appointments` without `date` or `sessionId` around UTC/Colombo midnight rollover (`20:00Z` = next day in `Asia/Colombo`). | Defaults `date` to `Asia/Colombo` today, masks patient phone numbers, and exposes zero visit `reason` or clinical note fields. | `ManagerReceptionService`, `ManagerReceptionServiceTest` | Implemented (awaiting Maven run) |
| TC-16 | `MN-03`, `BR-08`, `SEC-10` | Call `PATCH /api/v1/manager/appointments/{id}/arrive` for a `BOOKED` appointment, then repeat when already `ARRIVED` or `CANCELLED`. | First call sets `ARRIVED` and persists `APPOINTMENT_ARRIVED` `AuditLog`; invalid transitions throw `409 ResourceConflictException`. | `ManagerReceptionService`, `ManagerReceptionServiceTest` | Implemented (awaiting Maven run) |
| TC-17 | `MN-03`, `FR-13`, `BR-11` | Call `POST /api/v1/manager/appointments/{id}/payment` with exact session fee (`CASH`/`CARD`), wrong fee amount, or duplicate payment attempt. | Exact fee persists `Payment` (`paid`, `recordedBy`, `paidAt`), marks appointment `paid`, writes `PAYMENT_RECORDED` `AuditLog`; wrong fee returns `400`; duplicate returns `409`. | `ManagerReceptionService`, `ManagerReceptionServiceTest` | Implemented (awaiting Maven run) |
| TC-18 | `MN-03`, `BR-01`–`BR-05` | Call `POST /api/v1/manager/appointments/walk-in` for eligible patient and session, and verify delegation. | Delegates directly to `AppointmentService.book` (preserving locks/cutoffs/capacity) and writes `WALK_IN_APPOINTMENT_CREATED` `AuditLog` without clinical payload. | `ManagerReceptionService`, `ManagerReceptionServiceTest` | Implemented (awaiting Maven run) |

### 5. FR-018 / FR-14 Notices & Feedback Moderation

| Case ID | Requirement / Rule | Test Scenario & Steps | Expected Outcome | Source Evidence / Verification | Status |
|---|---|---|---|---|---|
| TC-19 | `FR-018`, `FR-14`, `SEC-10` | Create, update, publish/unpublish (`PATCH /publish`), and delete notices via `/api/v1/manager/notices/**`; test missing ID. | Persists updates and `AuditLog` records (`NOTICE_CREATED`, `NOTICE_UPDATED`, `NOTICE_PUBLISHED`, `NOTICE_DELETED`); missing ID throws `404 ResourceNotFoundException`. | `ManagerNoticeService`, `ManagerNoticeAndFeedbackServiceTest` | Implemented (awaiting Maven run) |
| TC-20 | `FR-018`, `FR-01` | Request `GET /api/v1/public/notices` unauthenticated when both published and draft notices exist. | Returns only `published = true` notices ordered cleanly with `200 OK`. | `PublicDiscoveryController`, `PublicDiscoveryService` | Source verified (awaiting Maven run) |
| TC-21 | `FR-018`, `PRIV-001` | Manager calls `PATCH /api/v1/manager/feedback/{id}/approve`, `/hide`, and `DELETE /{id}`. | Updates feedback status (`approved`, `hidden`), records `AuditLog`, and DTO excludes patient contact/clinical/reason fields. | `ManagerFeedbackService`, `ManagerNoticeAndFeedbackServiceTest` | Implemented (awaiting Maven run) |
| TC-22 | `FR-018`, `FR-08` | Unauthenticated client calls `GET /api/v1/public/feedback`; Customer calls `POST /api/v1/customer/feedback`. | Public endpoint returns `200 OK` with `approved` feedback only; Customer endpoint enforces owned `COMPLETED` appointment and 1–5 rating. | `PublicFeedbackService`, `ManagerNoticeAndFeedbackServiceTest`, `ManagerNoticeAndFeedbackSecurityTest` | Implemented (awaiting Maven run) |

### 6. FR-019 / MN-04 Operational Reports & Privacy Boundaries

| Case ID | Requirement / Rule | Test Scenario & Steps | Expected Outcome | Source Evidence / Verification | Status |
|---|---|---|---|---|---|
| TC-23 | `MN-04`, `FR-019`, `BR-11` | Call `GET /api/v1/manager/reports/daily-revenue` with default dates, `fromDate > toDate`, and `> 366`-day range. | Defaults to 7-day `Asia/Colombo` window; rejects invalid/oversized ranges (`400`); totals paid count, cash, card, and total LKR (`HALF_UP`). | `ManagerReportService`, `ManagerReportServiceTest` | Implemented (awaiting Maven run) |
| TC-24 | `MN-04`, `FR-019` | Call `GET /api/v1/manager/reports/doctor-load` with populated vs zero-capacity sessions. | Aggregates `sessionCount`, `totalCapacity`, `bookedCount`, `completedCount`, `noShowCount`, and `utilizationPercentage` (`0.00` when capacity is 0). | `ManagerReportService`, `ManagerReportServiceTest` | Implemented (awaiting Maven run) |
| TC-25 | `FR-019`, `FR-15` | Call `GET /api/v1/manager/reports/operational-summary`. | Computes daily appointment counts, `PHYSICAL` vs `ONLINE` split + percentages, overall no-show rate (`0.00` safe), ranked top doctors with deterministic ties, and approved-only doctor average ratings. | `ManagerReportService`, `ManagerReportServiceTest` | Implemented (awaiting Maven run) |
| TC-26 | `PRIV-001`, `FR-021` | Inspect serialized fields across all MN-04 report DTOs (`DailyRevenue`, `DoctorLoad`, `OperationalSummary`). | Zero patient names, phone numbers, NICs, visit reasons, chat content, or clinical notes are present in any report DTO. | `ManagerReportServiceTest`, `ManagerReportService` | Implemented (awaiting Maven run) |

### 7. Real-Time STOMP/WebSockets & Notifications (`FR-016`, `RT-01`, `RT-02`, `RT-04`, `RT-SEC`)

| Case ID | Requirement / Rule | Test Scenario & Steps | Expected Outcome | Source Evidence / Verification | Status |
|---|---|---|---|---|---|
| TC-27 | `RT-SEC` | Send STOMP `CONNECT` frames with no `Authorization` header, non-`Bearer` scheme, or revoked JWT. | Rejected by `WebSocketAuthChannelInterceptor` with `AccessDeniedException`; valid JWT binds `Long userId` principal and `ROLE_*` authority. | `RealtimeNotificationAndWebSocketTest` | Implemented (awaiting Maven run) |
| TC-28 | `RT-SEC`, `SEC-07` | Test `SUBSCRIBE` to `/user/202/queue/notifications` as user `101`, `/topic/sessions/10/queue` as unenrolled customer, `/topic/internal/secrets`, and `SEND` directly to `/topic/sessions/10/queue`. | All cross-user, unauthorized session queue, unmapped destination, and direct client `SEND` spoofing attempts throw `AccessDeniedException`; own `/user/queue/notifications`, enrolled queue, and `/topic/sessions/*/availability` succeed. | `RealtimeNotificationAndWebSocketTest`, `WebSocketAuthChannelInterceptor` | Implemented (awaiting Maven run) |
| TC-29 | `FR-016`, `RT-04`, `PRIV-001` | Delay (`delaySession`) and cancel (`cancelSession`) session `10` having patients `2001` & `2002` while unrelated user `9999` has no booking on session `10`. | `Notification` DB rows and `UserNotificationEvent`s target only `2001` & `2002` (never `9999`), include `BR-06` updated slot times on delay, and exclude `reasonCiphertext`/clinical data. | `RealtimeNotificationAndWebSocketTest`, `ManagerSessionService` | Implemented (awaiting Maven run) |
| TC-30 | `RT-01`, `RT-02` | Execute `AppointmentService.book`, `ManagerReceptionService.markArrived`, and `DoctorAppointmentService.updateAppointmentStatus` (`ARRIVED -> IN_CONSULTATION`). | Publishes `SessionAvailabilityUpdateEvent` (`remainingSlots`, `bookedCount`, `maxPatients`) and `SessionQueueUpdateEvent` (`ARRIVED`, `IN_CONSULTATION`, `currentAppointmentNumber`, `IN_PROGRESS`) without PII. | `RealtimeNotificationAndWebSocketTest` | Implemented (awaiting Maven run) |
| TC-31 | `RT-01`, `RT-02`, `RT-04` | Publish queue, availability, and user notification events inside a Spring `@EnableTransactionManagement` transaction that throws (`rollback`) vs succeeds (`commit`). | Rolled-back transaction invokes `SimpMessagingTemplate` **0 times**; committed transaction delivers all 3 STOMP destinations. | `RealtimeNotificationAndWebSocketTest` (`afterCommitListenerPublishesOnCommitAndEmitsZeroEventsOnRollback`) | Implemented (awaiting Maven run) |
| TC-32 | `RT-01`, `RT-02`, `RT-04`, `RT-SEC`, `TR-04` | Open browser on `/staff/sessions` & `/staff/appointments` as `MANAGER` alongside another tab; perform booking, `Mark Arrived`, and `delaySession`. Verify `NotificationBell.tsx`, `/api/v1/realtime/session`, and `wss://`/`ws://` reconnect. | Session capacity/remaining slots update live on `/staff/sessions`; queue statuses & "Now Serving" badge update live on `/staff/appointments`; affected patient bell updates badge & dropdown live with "Mark read"/"Mark all read". | `realtime-client.ts`, `NotificationBell.tsx`, `ManagerSessionsPanel.tsx`, `ManagerReceptionPanel.tsx` | Frontend wired (awaiting local `npm run check` & browser verification) |

---

## Reproducible Verification Commands

Run locally from the repository root (`medichannel/`) against your local PostgreSQL and Node environment:

```powershell
# 1. Backend compilation + full Manager & Real-Time JUnit 5 suites
Set-Location backend
.\mvnw.cmd -o "-Daether.syncContext.named.factory=noop" "-Dtest=ManagerMasterDataServiceTest,ManagerSessionServiceTest,ManagerReceptionServiceTest,ManagerReportServiceTest,ManagerNoticeAndFeedbackServiceTest,ManagerCatalogAndSessionSecurityTest,ManagerReceptionAndReportSecurityTest,ManagerNoticeAndFeedbackSecurityTest,NotificationControllerSecurityTest,RealtimeNotificationAndWebSocketTest" test

# 2. Frontend TypeScript, ESLint, and production build checks
Set-Location ..\frontend
npm run check
```
