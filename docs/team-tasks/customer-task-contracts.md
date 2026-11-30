# MediChannel CUSTOMER Module Task Contracts

**Discovery date:** 30 November 2026
**Module scope:** Public doctor/session discovery and authenticated CUSTOMER (patient-facing) workflows
**Repository state:** `dev` branch; existing documentation changes were preserved
**Document status:** Proposed contracts only; no application work is authorized

**Primary owner:** Developer 1. The authoritative five-person ownership and shared-file boundaries are in [master-team-task-allocation.md](master-team-task-allocation.md). Developer 1 owns the CUSTOMER UI, customer-specific integration and role tests; this does not transfer shared authentication/BFF/STOMP security to Developer 1 or the appointment-allocation engine to Developer 1.

### Ownership clarifications

- `CT-01`/`CT-02` own CUSTOMER registration/profile workflows and customer data mapping. Team Lead owns shared identity/security policy and migration review.
- `CT-03` owns the public/CUSTOMER discovery experience; Developer 2 owns doctor/session domain reads, and Developer 3 owns manager-maintained reference/session data.
- `CT-04` owns the customer booking experience and approved API integration. Developer 2 owns the transactional appointment allocator and booking invariants; do not duplicate that logic in the client/controller.
- `CT-06` owns the customer cancellation flow; Developer 2 owns the shared cancellation business rule, and Developer 3 owns manager-initiated session cancellation.
- `CT-07`/`CT-12` own customer-facing consultation/realtime consumption. Team Lead owns shared STOMP authentication and per-subscription/message authorization; Developer 2 owns doctor-side consultation and event production.
- `CT-11` owns CUSTOMER-focused auth integration evidence. Any PostgreSQL integration target requires explicit approval; Team Lead owns shared auth/database policy.

## Executive summary

The existing CUSTOMER module is a partial authentication shell, not a working patient service:

- Registration is partially implemented for email/password only.
- Login, generic credential failure, five-failure lockout, JWT session cookies, `/me`, and logout have source and focused test evidence.
- The patient layout is role-protected as canonical `CUSTOMER`, but frontend route labels remain `/patient/*`.
- The profile page returns `null`.
- The appointments page is a placeholder.
- The customer dashboard contains hard-coded totals and hard-coded recent activity text.
- No public doctor/session search implementation was found.
- No session, appointment, payment, consultation, feedback, notification, or encrypted patient-profile domain implementation was found.
- The database contains schema support for some of these areas, but schema presence does not prove working behavior.

The following contracts cover incomplete or defective CUSTOMER behavior only. Rescheduling is not a mandatory assignment requirement and is therefore omitted unless the team later approves it as an enhancement.

## Existing implementation status

| Area | Status | Verified evidence |
|---|---|---|
| Canonical CUSTOMER role | Partially implemented | `auth-contract.ts` maps `CUSTOMER` to `/patient`; `requireRole("CUSTOMER")` protects the patient layout |
| Registration | Partially implemented | Public endpoint accepts email/password, fixes role to `CUSTOMER`, encrypts email, creates HMAC and BCrypt hash |
| Login and lockout | Implemented but incomplete | Canonical roles, five failures, 15-minute lockout and expiry boundaries have focused tests; PostgreSQL concurrency and some runtime persistence remain incomplete |
| Profile | Not implemented | `profile/page.tsx` returns `null`; no `Patient` JPA entity or profile API found |
| Public doctor search | Not implemented | Public landing page has no filters or live session data; no doctor/session controller or public API found |
| Session discovery | Not implemented | No customer-facing session API or frontend implementation found |
| Booking | Not implemented | No appointment/session service, repository, entity mapping, controller or UI exists |
| Appointment history | Not implemented | Appointment page is a `BasicPage`; customer dashboard values are static |
| Cancellation | Not implemented | Schema has cancellation fields; no service/API/UI confirmation logic exists |
| Live queue and availability | Not implemented | No WebSocket broker, STOMP destination or customer live-state client exists |
| Online consultation | Not implemented | Schema-only consultation/chat tables; no room lifecycle or STOMP implementation |
| Consultation record and feedback | Not implemented | No encrypted summary/prescription API or feedback submission implementation |
| In-app notifications | Not implemented | Notification table only; no publisher, REST query or recipient delivery logic |
| Customer dashboard | Partially/defectively implemented | Layout is live/authenticated, but cards show fixed values and recent activity is placeholder text |

## Requirement traceability

| Assignment requirement | CUSTOMER module coverage |
|---|---|
| FR-01 | Public doctor/specialisation/date/type search, session details and live availability |
| FR-02 | CUSTOMER registration, login, validation and lockout |
| FR-03 | Customer-owned profile |
| FR-04 | Physical/online booking and confirmation values |
| FR-05 | Appointment history, status, payment status, now-serving and patient-ahead count |
| FR-06 | Confirmed cancellation with BR-07 |
| FR-07 | Join private online consultation after doctor starts appointment |
| FR-08 | Read/print consultation summary and prescription; submit one feedback |
| FR-09 | Three-away, called, delay/cancellation and consultation-started notifications |
| BR-01-BR-08 | Session, booking, cancellation and appointment lifecycle rules |
| BR-09-BR-11 | Online-room privacy, data validation, encryption and retained history |
| RT-01-RT-04 | Queue, availability, private chat and notification delivery |
| Security Section 8 | HTTPS, JWT cookie, server authorization, safe errors and encrypted personal data |

## Prioritized task contracts

### CT-01 — Complete CUSTOMER registration contract

**1. Task ID and title**

- `CT-01` — Complete CUSTOMER registration

**2. Business objective**

Create an assignment-compliant CUSTOMER account using all registration fields required for later profile and booking ownership.

**3. Assignment requirement reference**

- FR-02
- BR-10
- Section 9

**4. Current implementation and evidence**

- `/api/v1/auth/register` accepts only `email` and `password`.
- `RegistrationRequest` defines only those fields.
- The frontend register form collects only email/password.
- `UserCreationService` fixes public role to `CUSTOMER`, normalizes email, creates AES ciphertext, HMAC and BCrypt password hash.
- Password policy and duplicate-email behavior have focused tests.
- NIC, full name, DOB, gender, phone and address are absent.

**5. Exact missing functionality**

- Define and approve the registration/profile request contract.
- Add required customer fields and bean validation for NIC and phone.
- Create or atomically update the `patients` record and `users` record.
- Add NIC HMAC and encrypted NIC/phone/address/DOB/name/gender persistence.
- Return a safe success response and generic duplicate/validation responses.
- Connect field-level frontend errors.

**6. Frontend files likely involved**

- `frontend/app/(auth)/register/page.tsx`
- `frontend/app/api/v1/auth/register/route.ts`
- `frontend/lib/auth-client.ts`
- Shared form/feedback components

**7. Backend files likely involved**

- `backend/src/main/java/com/medichannel/backend/dto/RegistrationRequest.java`
- `AuthenticationController.java`
- `UserCreationService.java`
- New `Patient` entity, repository and customer creation service
- New profile/encryption services for NIC and personal fields
- `GlobalExceptionHandler.java`

**8. Database impact**

- Migration is required to reconcile the existing `patients` schema and add missing mappings/constraints.
- Reconcile the existing standalone and Flyway role vocabulary before implementation.
- Existing-user and existing-patient data impact must be reviewed.
- A reviewed forward migration is required; no existing migration may be edited.

**9. API contract and dependencies**

Proposed contract:

- `POST /api/v1/auth/register`
- Request fields: fullName, nic, dateOfBirth, gender, phone, email, address, password
- Responses: `201` created, `400` validation, `409` duplicate email/NIC, `503/502` unavailable as the existing BFF convention determines

Exact field names and required/nullability remain team-lead decisions.

**10. Authorization and data privacy**

- Public registration only.
- Server always forces `CUSTOMER`; browser-supplied role must be ignored.
- Plaintext sensitive values must not appear in logs or public responses.
- Random-IV AES-256-GCM and separate HMAC for email/NIC are required.

**11. Acceptance criteria**

- Valid Sri Lankan NIC and `07XXXXXXXX` phone are accepted.
- Missing/invalid fields return field-level errors.
- Duplicate email or NIC is rejected safely.
- Password policy remains enforced.
- A CUSTOMER and linked patient record are created atomically.
- Sensitive values are stored as ciphertext/HMAC and never returned by unauthenticated APIs.

**12. Required tests**

- MVC and service boundary tests for every field.
- Valid/invalid NIC and phone parameter sets.
- Duplicate email and duplicate NIC.
- Transaction rollback.
- Encryption/HMAC persistence integration on disposable PostgreSQL.
- Frontend bound-form, loading, success and field-error tests.

**13. Definition of done**

- Contract, migration and implementation are approved.
- Focused tests and a local disposable-database integration test pass.
- Sensitive values and logs are reviewed.
- Documentation and traceability are updated.

**14. Estimated complexity**

- Large

**15. Dependencies**

- Team lead: registration contract, profile field requirements and migration approval.
- Developer 1: security and profile foundation.
- Developer 1: customer profile/JPA work; Team Lead reviews shared schema and migration; Developer 2 owns appointment/session domain mapping, not customer profile ownership.

### CT-02 — Implement CUSTOMER profile view and update

**1. Task ID and title**

- `CT-02` — Customer-owned profile view and update

**2. Business objective**

Allow one CUSTOMER to view and update only their own profile.

**3. Assignment requirement reference**

- FR-03
- BR-10
- BR-11
- Security medical/personal privacy requirements

**4. Current implementation and evidence**

- `frontend/app/(patient)/patient/profile/page.tsx` returns `null`.
- No patient profile controller, service, repository or JPA `Patient` entity exists.
- The schema's `patients` table contains ciphertext-named fields and a `nic_hmac`.
- No profile ownership check exists.

**5. Exact missing functionality**

- Add profile read and update DTOs.
- Derive patient identity from authenticated JWT, never a browser-supplied customer ID.
- Enforce NIC, phone, email, DOB, gender and address validation.
- Decrypt only authorized response fields and re-encrypt changed values.
- Implement consistent `200/400/401/403/404/409` behavior.

**6. Frontend files likely involved**

- `frontend/app/(patient)/patient/profile/page.tsx`
- New/profile reusable forms
- `frontend/lib/api.ts` or one approved shared API helper
- Patient layout/navigation

**7. Backend files likely involved**

- New `CustomerProfileController`, service, DTOs
- New or completed `Patient` entity/repository
- Personal-data encryption/HMAC services
- `SecurityConfig`

**8. Database impact**

- A forward migration may be needed for `Patient` mapping and profile constraints.
- Existing `patients.user_id` and HMAC uniqueness can support ownership and uniqueness.
- Cascading deletion is a risk because BR-11 requires retained history.

**9. API contract and dependencies**

Proposed:

- `GET /api/v1/customers/me/profile`
- `PUT /api/v1/customers/me/profile`

The exact `/customers/me` versus `/patients/me` route is a team-lead/API convention decision. The assignment uses CUSTOMER but patient is the frontend label.

**10. Authorization and data privacy**

- Only role `CUSTOMER` may call these routes.
- Record lookup must use the authenticated user ID.
- A request cannot change or read another patient's record.
- MANAGER/ADMIN receive no profile implementation privilege unless separate assignment requirements explicitly require a field.
- Email/NIC uniqueness uses HMAC.

**11. Acceptance criteria**

- Customer sees only their own profile.
- Invalid and duplicate values are rejected.
- Changed ciphertext has a fresh nonce.
- HMAC uniqueness remains correct.
- Cross-user and unauthenticated requests return `403/401`.

**12. Required tests**

- Valid/invalid profile fields.
- Own update success.
- Cross-user ID denial.
- Anonymous/wrong-role denial.
- Ciphertext, NIC HMAC and unique email/NIC persistence.
- Frontend loading/error/empty/field-error states.

**13. Definition of done**

- Authenticated profile journey works end-to-end.
- Ownership and encryption are verified with synthetic data.
- No sensitive values leak into logs or API errors.

**14. Estimated complexity**

- Large

**15. Dependencies**

- CT-01
- Reviewed patient schema contract
- Developer 1 security implementation

### CT-03 — Implement public doctor discovery and session availability

**1. Task ID and title**

- `CT-03` — Doctor and session discovery

**2. Business objective**

Allow a guest or CUSTOMER to find doctors and matching physical/online sessions.

**3. Assignment requirement reference**

- FR-01
- BR-01
- BR-05
- RT-02

**4. Current implementation and evidence**

- Public landing page is marketing content only.
- No public search/session endpoint or Java doctor/session domain model exists.
- `specialisations`, `doctors`, `rooms`, `sessions` exist in schema but have no JPA mappings.

**5. Exact missing functionality**

- Search by doctor name, specialisation, date and `PHYSICAL`/`ONLINE`.
- Return session date/time, room for physical sessions, fee, status and numbers remaining.
- Exclude inactive doctors and ineligible/closed sessions.
- Provide pagination, empty state and safe sorting.

**6. Frontend files likely involved**

- `frontend/app/(public)/page.tsx`
- New public search components
- Reusable loading/error/empty/result components
- Shared API helper

**7. Backend files likely involved**

- New session/doctor/specialisation controllers and DTOs
- New services and JPA repositories/entities
- Public security rule in `SecurityConfig`

**8. Database impact**

- JPA entities and constraints for doctor, specialisation, room and session.
- Migration needed to correct session room nullability and lifecycle status values.
- Add or preserve indexes for doctor/specialisation/date/type lookups.

**9. API contract and dependencies**

Proposed:

- `GET /api/v1/public/doctors?name=&specialisation=&date=&sessionType=&page=&size=`
- `GET /api/v1/public/sessions/{sessionId}`

Payload names and pagination envelope require team-lead approval.

**10. Authorization and data privacy**

- Search is public.
- Responses must not expose staff-only or patient-only fields.
- Session availability is derived from persisted booking state.

**11. Acceptance criteria**

- Each supported filter works and combines correctly.
- Physical sessions include required room details; online sessions omit a room.
- Numbers remaining change after approved booking/cancellation.
- Closed, inactive and overlapping sessions are not incorrectly exposed.

**12. Required tests**

- Filter and pagination boundaries.
- Empty/inactive/session-type cases.
- Physical/online response shape.
- Asia/Colombo date/time boundaries.
- Public anonymous access and no sensitive field exposure.

**13. Definition of done**

- Public discovery is implemented and verified.
- Session/domain mappings agree with approved schema.
- Live availability is separately connected when CT-12 is implemented.

**14. Estimated complexity**

- Large

**15. Dependencies**

- Manager owns doctor/reference/session configuration; Developer 2 owns doctor schedule/appointment domain behavior; Team Lead coordinates the shared schema decision.
- Team-lead migration approval.
- CT-12 for live availability updates.

### CT-04 — Implement secure appointment booking

**1. Task ID and title**

- `CT-04` — Physical/online appointment booking

**2. Business objective**

Allow a CUSTOMER to reserve a physical or online session without duplicate or out-of-capacity appointment numbers.

**3. Assignment requirement reference**

- FR-04
- BR-01 through BR-06
- BR-11
- RT-02

**4. Current implementation and evidence**

- Appointment page is a placeholder.
- No appointment controller/service/repository/entity exists.
- Schema has unique session/number and counters, but no allocator or booking service.
- BFF catch-all allows CRUD paths only.

**5. Exact missing functionality**

- Select session and enter reason for visit.
- Derive CUSTOMER/patient identity from authentication.
- Revalidate session state, type, room, cutoffs and capacity.
- Atomically allocate the next non-reused number.
- Enforce one active appointment per CUSTOMER/session.
- Return number, estimate, booking reference and room for physical sessions.
- Encrypt reason for visit.
- Publish availability update after commit.

**6. Frontend files likely involved**

- `frontend/app/(patient)/patient/appointments/page.tsx`
- New booking form/modal/result components
- Public session detail components
- `frontend/lib/api.ts` and the catch-all/BFF routing

**7. Backend files likely involved**

- New appointment controller and request/response DTOs
- New appointment/session services and repositories
- New or completed JPA entities
- `SecurityConfig`
- STOMP publisher, separate contract

**8. Database impact**

- Complete appointment/session JPA mappings.
- Forward migrations for lifecycle/check constraints, online room nullability and active-state uniqueness.
- Add concurrency-safe allocator and uniqueness constraints.
- Retain appointment history; do not delete rows.

**9. API contract and dependencies**

Proposed:

- `POST /api/v1/appointments`
- Request: `{ "sessionId": ..., "reason": ... }`
- Response: appointment ID/reference, number, estimated time, status, payment status and physical room

No exact endpoint or response envelope is established; team lead/API ownership must approve.

**10. Authorization and data privacy**

- Only authenticated `CUSTOMER`.
- Patient ID comes from the authenticated principal.
- Browser-supplied reason is validated and encrypted.
- No doctor or manager-only fields in the response.

**11. Acceptance criteria**

- Capacity 1-60 and slot duration 5-30 are enforced.
- Booking cutoff is exact and uses Asia/Colombo.
- Concurrent final-slot requests produce one success and capacity/no-overbooking.
- Number is never duplicated or reused.
- One active booking per CUSTOMER/session is enforced.
- Duplicate terminal-status retry is handled explicitly.

**12. Required tests**

- Physical/online, before/exact/after cutoff.
- Capacity boundaries and concurrent last slot.
- Rollback and number non-reuse.
- Duplicate active booking.
- Estimate formula with and without delay.
- Cross-user/caller-supplied patient ID denial.

**13. Definition of done**

- Booking vertical slice passes backend and integration tests.
- Customer can complete it through the UI.
- Database counters and status constraints agree with service behavior.
- Approval and privacy evidence are documented.

**14. Estimated complexity**

- Large

**15. Dependencies**

- CT-03
- CT-01/CT-02 identity and patient mapping
- Developer 2 appointment allocator/domain implementation and Developer 3 session configuration
- CT-12 availability publication

### CT-05 — Implement CUSTOMER appointment history and live queue view

**1. Task ID and title**

- `CT-05` — Appointment history and live queue

**2. Business objective**

Let a CUSTOMER view only their own upcoming/past appointments and current queue state.

**3. Assignment requirement reference**

- FR-05
- BR-08
- RT-01

**4. Current implementation and evidence**

- Patient appointments route is a placeholder.
- Dashboard totals are hard-coded.
- No customer appointment read API exists.

**5. Exact missing functionality**

- Paginated upcoming/past appointment list.
- Appointment status and payment status.
- Session doctor, type, date/time and physical room.
- Now-serving number for running sessions.
- Exact patients-ahead count.
- Live updates for queue state.

**6. Frontend files likely involved**

- `frontend/app/(patient)/patient/appointments/page.tsx`
- `frontend/app/(patient)/patient/dashboard/page.tsx`
- New appointment/list/detail components
- STOMP client once approved

**7. Backend files likely involved**

- Customer appointment controller/query service
- Appointment/session entities and repositories
- Queue calculation service
- STOMP queue publisher

**8. Database impact**

- Appointment/status/payment and session-state mappings.
- Reviewed indexes for customer/upcoming/past and session queue queries.
- No deletion of historical records.

**9. API contract and dependencies**

Proposed:

- `GET /api/v1/appointments/me?view=upcoming|past&page=&size=`
- `GET /api/v1/appointments/me/{appointmentId}`

The exact pagination and payment response fields require approval.

**10. Authorization and data privacy**

- Query only appointments linked to the authenticated user.
- No manager/doctor-only fields or unrelated patient names.
- Subscription authorization must match RT-01.

**11. Acceptance criteria**

- Upcoming/past filters are correct and paginated.
- Cross-user requests are denied.
- Now-serving and ahead counts agree with persisted/real-time state.
- Completed/cancelled/no-show terminal states are displayed correctly.

**12. Required tests**

- Upcoming/past, status, payment and empty states.
- Owner/wrong owner/anonymous/wrong-role.
- Queue boundaries and running-session counts.
- STOMP unauthorized subscription if realtime is added.

**13. Definition of done**

- Customer list/detail is usable and live queue is correct.
- Backend remains authority for the displayed queue.
- No static dashboard metrics remain for customer data.

**14. Estimated complexity**

- Large

**15. Dependencies**

- CT-04
- Doctor queue-state implementation
- CT-12 RT-01

### CT-06 — Implement customer appointment cancellation

**1. Task ID and title**

- `CT-06` — Confirmed appointment cancellation

**2. Business objective**

Cancel an unpaid CUSTOMER appointment within the permitted window while retaining history and freeing capacity according to the approved booking rule.

**3. Assignment requirement reference**

- FR-06
- BR-07
- BR-11
- RT-02
- RT-04

**4. Current implementation and evidence**

- No cancellation endpoint/service/UI exists.
- Schema has `cancelled_at` and payment/status fields.
- No confirmation or unpaid/time-window enforcement exists.

**5. Exact missing functionality**

- Confirm cancellation in the frontend.
- Validate authenticated ownership.
- Validate unpaid status.
- Validate exact three-hour cutoff using Asia/Colombo.
- Set terminal status and cancellation timestamp without deleting records.
- Release availability or preserve the allocated number according to the approved BR-03 interpretation.
- Notify the customer and publish availability.

**6. Frontend files likely involved**

- `frontend/app/(patient)/patient/appointments/page.tsx`
- Confirmation dialog/button components
- Loading/error/success states

**7. Backend files likely involved**

- Appointment cancellation controller/service
- Appointment/payment repositories
- Notification and STOMP publishers

**8. Database impact**

- Status and `cancelled_at` mapping.
- Payment status model needs clarification.
- No `DELETE` operation on appointment history.

**9. API contract and dependencies**

Proposed:

- `POST /api/v1/appointments/me/{appointmentId}/cancel`
- Optional confirmation value is prohibited unless it adds server-side meaningful validation.

**10. Authorization and data privacy**

- Authenticated CUSTOMER and exact appointment owner.
- Browser cannot supply a customer ID.
- Paid appointments and repeated cancellation are denied.

**11. Acceptance criteria**

- Paid or late cancellation is rejected.
- Exact three-hour boundary is tested.
- Cancelled record remains visible in history.
- Number is never reused.
- Availability update is published only after commit.

**12. Required tests**

- Before/exact/after cutoff.
- Paid/unpaid.
- Wrong owner.
- Repeated cancellation.
- Record retained.
- Live availability/notification recipient.

**13. Definition of done**

- Cancellation works end-to-end with retained data.
- Concurrency and payment cutoffs pass.
- Unrelated users receive no notification.

**14. Estimated complexity**

- Medium

**15. Dependencies**

- CT-04
- Approved payment status/cardinality
- CT-09 notifications
- CT-12 realtime availability

### CT-07 — Implement secure online consultation join

**1. Task ID and title**

- `CT-07` — Join private customer consultation

**2. Business objective**

Let only the booked patient and assigned doctor join an online consultation after the doctor starts the appointment.

**3. Assignment requirement reference**

- FR-07
- BR-09
- RT-03

**4. Current implementation and evidence**

- Consultation/chat schema exists only.
- No consultation lifecycle, STOMP room or authorization found.
- Patient route pages contain no join flow.

**5. Exact missing functionality**

- Consultation starts only from an eligible doctor action.
- CUSTOMER may join only their own appointment.
- Room is private to patient and assigned doctor.
- Reconnect retains authorization.
- Ended room becomes read-only.

**6. Frontend files likely involved**

- `frontend/app/(patient)/patient/appointments/page.tsx`
- New consultation/chat screen component
- STOMP client and connection-state UI

**7. Backend files likely involved**

- Consultation lifecycle controller/service/entities
- Chat repository/service/DTO
- STOMP broker config, interceptors and message handlers
- `SecurityConfig`

**8. Database impact**

- Complete JPA mappings for consultation and chat.
- Chat migration or fields for ciphertext only and constraints.
- Retained consultation/chat history with status-based closure.

**9. API contract and dependencies**

Proposed REST:

- `GET /api/v1/appointments/me/{appointmentId}/consultation`
- `POST` is a doctor-owned start action, not customer-owned

Exact STOMP destinations and token handoff are unresolved.

**10. Authorization and data privacy**

- Every subscription and message must check ownership.
- MANAGER/ADMIN must never receive room content.
- Chat plaintext must not enter application logs.
- Chat payload is AES-256-GCM encrypted at rest.

**11. Acceptance criteria**

- Customer/doctor cannot join before start.
- Wrong patient/doctor/role is denied.
- Ended room rejects writes.
- Reconnected principal remains authorized.
- Payload length rejects 1001 characters and accepts 1000.

**12. Required tests**

- Start, early join, wrong participant, ended room and reconnect.
- Every STOMP subscribe/send authorization check.
- Ciphertext persistence and authorized decrypt.
- 1000/1001-character payload boundaries.

**13. Definition of done**

- Only the two authorized participants can use the private room.
- Room state and encrypted history are verified.
- All denial cases pass.

**14. Estimated complexity**

- Large

**15. Dependencies**

- Doctor consultation start implementation
- CT-04 appointment lifecycle
- STOMP token and destination contract

### CT-08 — Implement post-visit summary and feedback

**1. Task ID and title**

- `CT-08` — Consultation summary, prescription and feedback

**2. Business objective**

Let an eligible CUSTOMER securely read/print their own completed visit information and submit one feedback record.

**3. Assignment requirement reference**

- FR-08
- Section 4 privacy boundary
- Section 9

**4. Current implementation and evidence**

- Consultation and feedback tables exist only.
- No consultation summary/prescription read API or print view exists.
- No feedback service/controller exists.
- Customer and staff/doctor route labels do not enforce clinical API authorization.

**5. Exact missing functionality**

- Read completed consultation summary and prescription for the owner.
- Print-only view excluding unrelated patient/clinical data.
- Submit at most one feedback per appointment.
- Rating validation 1-5 and optional/comment limits.
- Moderation status and public approved-feedback behavior are manager-owned downstream dependencies.

**6. Frontend files likely involved**

- New patient consultation/summary page
- `frontend/app/(patient)/patient/appointments/page.tsx`
- Print stylesheet/reusable print component
- Feedback form component

**7. Backend files likely involved**

- Consultation read and feedback controllers
- Services and repositories
- Consultation/feedback DTOs
- Encryption services
- `SecurityConfig` and ownership checks

**8. Database impact**

- Complete JPA mappings for consultations and feedback.
- Preserve one feedback per appointment.
- No delete of visit history.
- Diagnose, advice and prescription remain AES-256-GCM ciphertext.

**9. API contract and dependencies**

Proposed:

- `GET /api/v1/appointments/me/{appointmentId}/consultation`
- `POST /api/v1/appointments/me/{appointmentId}/feedback`
- `GET /api/v1/appointments/me/{appointmentId}/feedback`

**10. Authorization and data privacy**

- Customer may read only their own completed visit.
- Treating doctor is also permitted to read/write during consultation.
- MANAGER/ADMIN may not receive notes, prescriptions, reasons or chat.
- Add audit record when a consultation record is opened.
- Printed view must not expose unrelated records.

**11. Acceptance criteria**

- Only owner/treating doctor can access medical content.
- MANAGER/ADMIN are denied.
- Feedback duplicate/invalid rating is rejected.
- Print view contains only permitted content.
- Visit remains retained and feedback is one-per-appointment.

**12. Required tests**

- Owner/treating doctor/wrong customer/MANAGER/ADMIN.
- Before-completion and after-completion access.
- Rating boundaries and duplicate feedback.
- Ciphertext persistence and print rendering.
- Audit event excludes medical content.

**13. Definition of done**

- Authorized read and print flow works.
- Feedback submission is unique and validated.
- Privacy tests pass.

**14. Estimated complexity**

- Large

**15. Dependencies**

- CT-04/CT-07
- Doctor consultation record implementation
- Manager feedback moderation for public visibility
- Audit implementation

### CT-09 — Implement CUSTOMER in-app notifications

**1. Task ID and title**

- `CT-09` — Customer notification delivery and read state

**2. Business objective**

Deliver persisted, recipient-specific in-app notifications for queue and session events.

**3. Assignment requirement reference**

- FR-09
- RT-04

**4. Current implementation and evidence**

- `notifications` table exists.
- No publisher, service, recipient selection or customer notification UI exists.

**5. Exact missing functionality**

- Create notification for called, three-numbers-away, delayed/cancelled session and consultation started.
- Persist events and implement read state.
- Paginate and return only the authenticated customer's notifications.
- Prevent duplicates under retry and reconnect.
- Publish to correct live recipients.

**6. Frontend files likely involved**

- New notification area in patient dashboard/layout
- Shared notification component
- STOMP client

**7. Backend files likely involved**

- Notification controller/service/repository/entity
- Event publishers integrated with doctor/session/booking/consultation services
- STOMP delivery handler
- Security configuration

**8. Database impact**

- Complete JPA mapping and reviewed notification indexes.
- Retain notification history.
- Add idempotency/deduplication fields if approved.

**9. API contract and dependencies**

Proposed:

- `GET /api/v1/notifications/me`
- `POST /api/v1/notifications/me/{notificationId}/read`

**10. Authorization and data privacy**

- Only recipient user may read/update a notification.
- STOMP destination subscriptions are recipient-authorized.
- No unrelated patient or clinical content.

**11. Acceptance criteria**

- Each required event reaches only its recipients.
- Called and three-away thresholds are correct.
- Read state cannot be changed by another user.
- Retry/delivery does not create duplicate visible notifications.

**12. Required tests**

- Each event trigger and recipient set.
- Cross-user read denial.
- Empty/paginated list.
- Duplicate/retry behavior.
- STOMP unauthorized subscription.

**13. Definition of Done**

- Persisted and live notification behavior pass.
- Recipient privacy and idempotency are verified.

**14. Estimated complexity**

- Medium

**15. Dependencies**

- CT-04 booking/cancellation
- Doctor queue/session implementation
- CT-07 consultation start
- STOMP contract

### CT-10 — Replace static CUSTOMER dashboard

**1. Task ID and title**

- `CT-10` — Backend-calculated customer dashboard

**2. Business objective**

Replace misleading static patient dashboard figures with authenticated, backend-calculated information.

**3. Assignment requirement reference**

- FR-05
- H/J rubric dashboard and live usability

**4. Current implementation and evidence**

- `patient/dashboard/page.tsx` hard-codes 08 total, 02 upcoming, 06 completed and 04 doctors.
- Recent activity is placeholder text.
- No customer dashboard service/query exists.

**5. Exact missing functionality**

- Return own appointment totals, upcoming/completed counts and consulted doctors.
- Return recent appointments owned by the authenticated CUSTOMER.
- Replace static values with loading/error/empty states.
- Update relevant values after booking/cancellation/status changes.

**6. Frontend files likely involved**

- `frontend/app/(patient)/patient/dashboard/page.tsx`
- `frontend/components/common/StatCard.tsx`
- `frontend/components/common/PageHeader.tsx`
- New dashboard components

**7. Backend files likely involved**

- Customer dashboard controller/query service
- Appointment/session/consultation repositories
- DTO projections

**8. Database impact**

- None for a read-only feature if mappings already exist.
- Reviewed indexes are needed for efficient owned appointment aggregation.

**9. API contract and dependencies**

Proposed:

- `GET /api/v1/customers/me/dashboard`
- Response fields for totals and recent appointments

**10. Authorization and data privacy**

- Derive identity only from JWT.
- Return only that customer's aggregates.
- No unrelated patient or clinical fields.

**11. Acceptance criteria**

- Counts match persisted fixture data.
- A wrong/anonymous request is denied.
- Empty and loading/error states work.
- No hard-coded appointment totals remain.

**12. Required tests**

- Fixture aggregates, date boundaries and terminal statuses.
- Unauthorized/wrong-role.
- Empty customer and frontend states.

**13. Definition of done**

- Dashboard is live and owner-scoped.
- Static values are removed.
- Backend aggregate evidence is documented.

**14. Estimated complexity**

- Medium

**15. Dependencies**

- CT-04 and CT-05
- Dashboard endpoint contract

### CT-11 — Verify PostgreSQL login lockout and JWT revocation

**1. Task ID and title**

- `CT-11` — Persistent login lockout and revocation integration

**2. Business objective**

Verify that CUSTOMER authentication remains correct across application restart and concurrent PostgreSQL transactions.

**3. Assignment requirement reference**

- FR-02
- BR-10
- Security authentication requirements

**4. Current implementation and evidence**

- `AuthenticationService` implements lockout and pessimistic lookup.
- V4 adds `locked_until`.
- V5 adds revoked-token storage.
- Focused unit/MVC tests pass.
- Database-backed concurrency and restart behavior are not fully evidenced.

**5. Exact missing functionality**

- Integration-test persistent five-failure lockout.
- Verify exact 15-minute boundary using real database timestamps.
- Verify concurrent failure/success races.
- Verify logout revocation with real repository integration.
- Verify active/inactive account behavior.

**6. Frontend files likely involved**

- `frontend/app/(auth)/login/page.tsx`
- Authentication route tests

**7. Backend files likely involved**

- `AuthenticationService.java`
- `JwtAuthenticationFilter.java`
- `RevokedTokenService.java`
- `UserRepository.java`
- `RevokedTokenRepository.java`

**8. Database impact**

- V4 and V5 already exist; no migration edit is required unless a defect is found.
- Cleanup for expired revocations may need a separate approved design.

**9. API contract and dependencies**

- Existing login/logout/me routes.
- No new public contract.

**10. Authorization and data privacy**

- Generic wrong-login response.
- No account existence or lockout status leaks.
- Revocation stores only JTI/expiry, never raw JWT.

**11. Acceptance criteria**

- Fifth failure persists for 15 minutes.
- Exact expiry permits reset.
- Concurrent attempts do not exceed the lock state.
- Logout revocation survives restart and blocks the same JTI.

**12. Required tests**

- PostgreSQL concurrency.
- Restart persistence.
- Exact UTC/Colombo boundary.
- Revocation persistence and expiry.

**13. Definition of done**

- Disposable PostgreSQL integration tests pass.
- Evidence is documented separately from mock/unit tests.

**14. Estimated complexity**

- Medium

**15. Dependencies**

- Approved local/disposable PostgreSQL target
- Team lead database authorization

### CT-12 — Implement CUSTOMER realtime queue and availability client integration

**1. Task ID and title**

- `CT-12` — Customer realtime queue and availability client

**2. Business objective**

Display approved RT-01 and RT-02 updates in the CUSTOMER experience. Shared STOMP authentication and subscription/message authorization belong to Team Lead task TL-05; doctor-side queue event production belongs to Developer 2.

**3. Assignment requirement reference**

- RT-01
- RT-02
- RT-03/RT-04 dependencies where relevant
- Shared transport security is TL-05

**4. Current implementation and evidence**

- A WebSocket dependency is declared.
- No STOMP broker, interceptor, destination or frontend client exists.
- No destination names or token handoff contract is approved.

**5. Exact missing functionality**

- Publish now-serving and patients-ahead updates.
- Publish session numbers-left after booking/cancellation.
- Subscribe using only Team Lead-approved destinations and token/cookie handoff.
- Render reconnect/loading/error states without widening data access.
- Do not define server-side authentication or authorization in this customer task.

**6. Frontend files likely involved**

- Patient appointments/dashboard
- Customer-facing realtime subscription/view; shared transport client changes coordinated with Team Lead
- Session detail/search components

**7. Backend files likely involved**

- No shared STOMP security changes. Consume queue/availability events produced by Developer 2/3 using TL-05-approved transport and payloads.

**8. Database impact**

- No customer-owned schema change is assumed. Any event persistence or queue field change requires TL-03 review and approval.

**9. API contract and dependencies**

Exact STOMP destinations, payloads and token handoff are unresolved and must be approved by TL-05 before implementation. REST polling must not be claimed as the WebSocket contract.

**10. Authorization and data privacy**

- Customer sees only owned or public queue information.
- Customer subscriptions expose only approved public queue state or the authenticated customer's own data.
- Team Lead owns server authorization of every subscription/message; connection-time authentication alone is insufficient.

**11. Acceptance criteria**

- Availability changes after committed booking/cancellation.
- Running-session now-serving updates reach approved recipients.
- The customer view receives only approved queue/availability events.
- Reconnect resumes only the approved customer-visible state.
- Production transport is WSS after separate authorized deployment verification.

**12. Required tests**

- Customer view/subscription ownership and role tests.
- Concurrent booking/cancellation event refresh.
- Duplicate/retry handling and reconnect UI state.
- Server STOMP connection/subscription/message authorization is verified under TL-05, not owned by this task.

**13. Definition of done**

- Customer RT-01/RT-02 view works against approved events.
- TL-05 provides security and protocol evidence.
- Destination and token contract are documented and approved.

**14. Estimated complexity**

- Large

**15. Dependencies**

- CT-04 and CT-05
- DR-02/DR-03 queue and availability producers
- TL-05 approved STOMP contract/security foundation

## Independent and sequential tasks

### Independent foundations

These can begin independently after team-lead approvals:

- CT-11 authentication integration verification
- CT-12 customer-client integration planning; Team Lead TL-05 owns the STOMP protocol/security contract
- CT-10 customer dashboard contract/design

Application implementation for CT-10 is not independent of CT-04/CT-05.

### Sequential implementation

1. Team-lead decisions: profile contract, API naming/pagination/error envelope, session schema, payment semantics, STOMP destinations/token handoff.
2. CT-11 security/integration baseline.
3. CT-01 registration/profile data foundation.
4. CT-02 profile view/update.
5. Session/doctor domain foundation and CT-03 public discovery.
6. CT-04 booking.
7. CT-05 history/queue and CT-06 cancellation.
8. CT-12 live availability/queue.
9. CT-07 consultation join.
10. CT-08 summary/feedback.
11. CT-09 notifications and CT-10 dashboard.

CT-09 is driven by several downstream events and should not be implemented as a frontend-only notification list.

## Dependencies and blockers

| Blocker | Effect | Required decision |
|---|---|---|
| Patient/profile contract | CT-01/CT-02 | Required fields, update semantics, NIC nullability, API DTOs |
| Session/appointment schema | CT-03/04/05/06 | Reconcile room nullability, statuses, counters and history constraints |
| Payment semantics | CT-06/05 | One or multiple payments, approved PENDING/PAID/method values |
| STOMP contract | CT-07/09/12 | Destinations, cookie/token handoff, reconnect and retry |
| Doctor/manager workflow dependencies | CT-05/07/08/09 | Booking states, start/end, call-next and check-in must be implemented |
| Migration approval | CT-01/03/04/08 | Separate approval and disposable-database verification |
| Live deployment | CT-12/09 | WSS routing, TLS, proxy and environment configuration |
| Production database and account data | CT-11 | Maintainer-approved disposable target, no real patient data |

## Suggested implementation sequence

1. Approve contracts and schema changes; no migration execution under this discovery task.
2. Implement CT-01 and CT-11 foundations.
3. Implement CT-02 profile ownership and encryption.
4. Implement CT-03 public session discovery.
5. Implement CT-04 booking before history/cancellation.
6. Implement CT-05, CT-06 and CT-10.
7. Implement CT-12 realtime availability and queue.
8. Implement CT-07, CT-08 and CT-09 after doctor and STOMP dependencies exist.
9. Complete frontend browser flows and 30-case evidence matrix.

## Testing plan

### Backend unit and MVC

- Registration/profile validation and password policy
- Canonical role and wrong-role denial
- Cross-owner appointment/profile/feedback/notification denial
- BR-01-BR-09 boundaries
- Estimate, cutoffs and Asia/Colombo handling
- Encryption/HMAC/password behavior
- STOMP subscription/message authorization
- JSON status/error behavior

### PostgreSQL integration

- Migrations and JPA validation
- Concurrent last-slot booking
- Duplicate active booking
- Number non-reuse and capacity
- Lockout persistence/concurrency
- JWT revocation persistence
- Ciphertext/HMAC persistence
- Retained cancellation and consultation history

### Frontend

- Registration and profile field-level validation
- Search/filter/empty/loading/error states
- Booking confirmation and failure states
- Appointment history/cancellation confirmation
- Consultation join/chat connection states
- Feedback rating bounds
- Notification read state
- Direct-route access behavior

### End-to-end

- Guest searches and opens a session.
- CUSTOMER registers, signs in and manages the own profile.
- CUSTOMER books physical and online sessions.
- CUSTOMER sees history, now serving and patients ahead.
- CUSTOMER cancels within the valid boundary.
- Doctor starts online consultation and only the assigned patient joins.
- CUSTOMER reads own post-visit data and submits one feedback.
- MANAGER/ADMIN cannot access protected clinical content.

## Files inspected

The discovery used direct source review of:

- Assignment and maintained architecture/traceability documentation
- Root and frontend README files
- `frontend/app/(auth)/`, `frontend/app/(patient)/`, `frontend/app/(public)/` and auth route handlers
- `frontend/lib/auth-contract.ts`, `server-auth.ts`, `server-bff.ts`, `auth-client.ts`
- `frontend/constants/navigation.ts`
- `frontend/components/common/BasicPage.tsx`
- Frontend authentication/BFF tests
- Backend authentication controller, DTO, service, security, entity and repository files
- Backend auth/security test classes
- Flyway V1-V5 and standalone database schema
- Security and CI configuration relevant to routing and deployment

## Evidence supporting findings

- Direct route/component inspection confirms the profile and appointment pages are not implemented workflows.
- Direct dashboard inspection confirms static figures.
- Backend source search found authentication and CRUD controllers but no customer profile, booking, consultation or notification controller/service/repository.
- Flyway/schema inspection confirms schema tables for several domains but also exposes unimplemented statuses, room nullability and role vocabulary conflicts.
- Authentication tests demonstrate partial login/registration behavior, not full profile or healthcare workflows.
- Frontend BFF tests demonstrate cookie/CSRF/Origin behavior and an endpoint allowlist limited to authentication and CRUD paths.
- Protected patient layout evidence verifies role usability checks but not backend healthcare ownership.

## Files proposed for documentation changes

- [docs/team-tasks/customer-task-contracts.md](./customer-task-contracts.md)

No existing application or documentation file is required to be modified by this discovery task.

## Uncertainties requiring team-lead decisions

- Exact registration/profile field names and NIC nullability.
- Whether a customer ID is stored as a `Patient` or directly linked to `User`.
- Canonical CUSTOMER API route naming and pagination/error-envelope conventions.
- Session and appointment migration semantics, including ONLINE room nullability and terminal statuses.
- Multiple versus one payment and the approved payment status model.
- Cancellation number retention/reuse behavior remains defined by BR-03 and needs implementation review.
- STOMP destinations, cookie/JWT handoff, reconnect and event idempotency.
- Public search and availability cache/refresh behavior.
- Production WSS/TLS routing and live deployment configuration.
- Whether rescheduling is treated as an enhancement; it is not required by the populated specification.
