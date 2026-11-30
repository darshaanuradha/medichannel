# MediChannel DOCTOR Task Contracts

**Primary owner:** Developer 2
**Requirements authority:** [Assignment specification](../assignment/assignment-specification.md)
**Ownership authority:** [Master team task allocation](master-team-task-allocation.md)

## Baseline

Canonical backend role is `DOCTOR`; the existing `/doctor` route shell is role-guarded. Current dashboard/appointments/patients pages contain static or placeholder content. No doctor profile/session/appointment/consultation domain controller, service, repository or entity mapping was found. Domain tables in V2 are schema only. No STOMP implementation or doctor workflow tests exist.

Every task below is owned by Developer 2. Its evidence field records current implementation and the exact gap; privacy/acceptance states acceptance criteria; tests/definition of done states verification; complexity/dependencies gives one estimate and named handoffs.

## DR-01 — Deliver doctor schedule and patient-list workflow

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Let an authenticated doctor see only their assigned sessions, appointment list and minimum permitted patient identity needed for care (FR-10).
- **Current implementation/evidence and exact missing functionality:** `frontend/app/(doctor)/doctor/appointments/page.tsx` and `patients/page.tsx` are placeholders; no matching API/domain backend exists.
- **Likely files:** Those pages and doctor layout/navigation; backend doctor controller/service/repository/DTO/entity under `backend/src/main/java/com/medichannel/backend/`; approved migrations only if needed.
- **Database impact:** Read approved doctor/session/appointment mappings; propose indexes or mappings only through TL-03 review.
- **API/dependencies:** Requires TL-01 query/pagination/status contracts, TL-02 ownership policy, MN-01/MN-02 session data. No browser-supplied doctor ID may select another doctor's records.
- **Authorization/privacy and acceptance criteria:** Backend derives doctor identity from auth; list is paginated and limited to assigned sessions; no unrelated customer or clinical details are exposed.
- **Required tests / definition of done:** Own/other-doctor access denial, pagination, empty/error/loading, query and field-minimization tests pass; UI and API both use authorized identity.
- **Estimated complexity / dependencies:** Large; TL-01/02, MN-01/02.

## DR-02 — Implement doctor queue and appointment state actions

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Let doctors start/advance/end their own sessions and call the next valid appointment while maintaining required statuses and queue counts (FR-11, BR-08, RT-01).
- **Current implementation/evidence and exact missing functionality:** No session/appointment state service or queue UI exists; schema states differ from assignment target.
- **Likely files:** Doctor dashboard/appointments pages; new backend service/controller/DTO/repository/entity; approved migration proposal; doctor queue tests.
- **Database impact:** Session/appointment lifecycle mappings or constraints may require a new approved migration; V1–V5 remain immutable.
- **API/dependencies:** Depends on TL-01 state-machine decisions, TL-03 schema approval, MN-02 session creation and DR-03 booking records. Queue event contract requires TL-05.
- **Authorization/privacy and acceptance criteria:** Only assigned doctor may transition sessions/appointments; enforce legal transitions server-side and prevent queue-number skips/duplicates.
- **Required tests / definition of done:** Transition table/boundaries, unauthorized doctor, concurrent call-next, queue order and two-client realtime tests; updates appear only to approved recipients.
- **Estimated complexity / dependencies:** Large; TL-01/03/05, MN-02, DR-03.

## DR-03 — Build transactional appointment allocation engine

- **Priority / baseline:** P0; NOT IMPLEMENTED and blocked on approved state/schema contract.
- **Objective / requirements:** Implement booking invariants as a shared backend business service consumed by CUSTOMER booking, not duplicate it in frontend/controllers (FR-04/05/06, BR-03–BR-07, RT-02).
- **Current implementation/evidence and exact missing functionality:** No appointment entity/repository/service/controller exists. Schema contains unique `(session_id, appointment_number)` but this alone does not establish atomic capacity handling, no-number-reuse, duplicate-active prevention or cutoff rules.
- **Likely files:** New appointment/session domain service/repository/entity/DTO tests under backend; approved Flyway migration proposal; customer booking/cancellation UI calls remain Developer 1.
- **Database impact:** Likely requires reviewed appointment/session mappings and concurrency-safe persistence constraints; confirm existing-data/rollout/recovery before approving migration.
- **API/dependencies:** TL-01 fixes active/terminal states, cancellation semantics, cutoff, estimate formula and API; TL-03 approves mappings; MN-02 owns session scheduling. Paths and DTO names remain unapproved.
- **Authorization/privacy and acceptance criteria:** Derive patient owner from authentication; reject duplicate active bookings; numbers start at 1, are unique, never reused and never exceed capacity under concurrent last-slot load; retain history. Enforce exact booking/cancellation cutoffs and Asia/Colombo time.
- **Required tests / definition of done:** Database-backed concurrent last-slot tests, uniqueness, retry/idempotency decision, no-reuse, capacity, active duplicate, cutoff boundary, estimate formula, cancellation retention and cross-customer denial pass on approved disposable PostgreSQL.
- **Estimated complexity / dependencies:** Large; TL-01/03, MN-02 and customer integration CT-04/06.

## DR-04 — Implement consultation, clinical record and private online chat

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Let the treating doctor conduct physical/online appointments, create clinical summary/prescription and use the approved private online consultation channel (FR-07/08, BR-09, RT-03).
- **Current implementation/evidence and exact missing functionality:** Consultation/chat schema only; no lifecycle, room service, clinical DTO, encrypted data mapping or STOMP handler/client exists.
- **Likely files:** Doctor patient/appointment UI; new consultation/record/chat backend layers and tests; approved JPA/migration proposals. CUSTOMER record/chat display is CT-07/08; shared STOMP security is TL-05.
- **Database impact:** Existing consultation/chat tables need approved mappings; room/status/encryption semantics may require new forward migration after TL-03 review.
- **API/dependencies:** Requires TL-01 statuses/record fields, TL-02 encryption/privacy, TL-03 schema, TL-05 room/chat destinations, DR-02 session start and DR-03 appointment.
- **Authorization/privacy and acceptance criteria:** Only patient owning the appointment and treating doctor can access specified content. MANAGER/ADMIN must never read notes, prescription, visit reason or chat. Persist clinical values encrypted per approved design; bound message size and validate authorship.
- **Required tests / definition of done:** Authorization for patient/doctor/other doctor/manager/admin, AES round-trip and ciphertext-at-rest, room eligibility, state transitions, message length, XSS-safe display, STOMP subscribe/send denial and reconnect.
- **Estimated complexity / dependencies:** Large; TL-01/02/03/05, DR-02/03, CT-07/08.

## DR-05 — Build the doctor frontend workflows

- **Priority / baseline:** P1; PARTIALLY IMPLEMENTED shell, workflows NOT IMPLEMENTED.
- **Objective / requirements:** Replace static doctor dashboard/appointments/patients content with usable assigned-session, queue and consultation workflows (FR-10/11, TR-04).
- **Current implementation/evidence and exact missing functionality:** Existing pages are role-protected but show hard-coded values or placeholders; no live API integration or workflow form state.
- **Likely files:** `frontend/app/(doctor)/doctor/dashboard/page.tsx`, `appointments/page.tsx`, `patients/page.tsx`, doctor layout/navigation, doctor-owned components and API client integration.
- **Database impact:** None; consumes approved role APIs.
- **API/dependencies:** DR-01–04 contracts and TL-04 BFF approval; TL-06 common UI/accessibility.
- **Authorization/privacy and acceptance criteria:** UI does not imply authorization; no unrelated patient/clinical fields; direct route access is denied by server/backend.
- **Required tests / definition of done:** Role browser tests for loading/empty/error, session transitions, patient list, consultation entry and narrow viewport; backend denial tests remain required.
- **Estimated complexity / dependencies:** Large; DR-01–04, TL-04/06.

## DR-06 — Verify doctor-domain behavior and role privacy

- **Priority / baseline:** P0; NOT IMPLEMENTED for domain flows.
- **Objective / requirements:** Provide focused automated tests for doctor-owned session, booking, consultation and access-control behavior (BR-01–BR-11, SEC, RT).
- **Current implementation/evidence and exact missing functionality:** Existing backend tests do not exercise healthcare workflows; no doctor UI tests exist.
- **Likely files:** `backend/src/test/`, `frontend/tests/` or approved role test location; use existing test tools.
- **Database impact:** Integration fixtures only against an explicitly approved disposable database; no migration execution by default.
- **API/dependencies:** DR-01–05, approved disposable DB for concurrency/migration tests, TL-08 test matrix.
- **Authorization/privacy and acceptance criteria:** Synthetic accounts and clinical data only; tests prove MANAGER/ADMIN and unrelated doctors cannot access clinical records.
- **Required tests / definition of done:** Include legal/illegal transitions, simultaneous final booking, queue order, status and timezone boundaries, encrypted clinical values, room overlap, chat/STOMP authorization and frontend state/error cases. Report actual results; no test-only security bypass.
- **Estimated complexity / dependencies:** Large; domain implementation and approved test environment.

## DR-07 — Supply fictional doctor, session and appointment fixtures

- **Priority / baseline:** P2; NOT IMPLEMENTED.
- **Objective / requirements:** Support assignment demos and tests with reproducible fictional doctor/session/appointment states (TR-02, PRES-02).
- **Current implementation/evidence and exact missing functionality:** No seed script for all roles/statuses was found; existing schema alone is not seed data.
- **Likely files:** Approved seed/test-fixture location and doctor-owned test data; coordinate with CT/MN/AD fixture owners and TL-03.
- **Database impact:** Inserts only synthetic records into a disposable/test DB; no automatic database reset or production seed.
- **API/dependencies:** Requires approved schema/status vocabulary and all required entities.
- **Authorization/privacy and acceptance criteria:** Entirely fictional; no real names/identifiers/contact/medical records. Fixtures cover only valid approved status combinations.
- **Required tests / definition of done:** Seed/fixture repeatability and referential integrity checked on disposable DB; document which demo scenarios are covered and not covered.
- **Estimated complexity / dependencies:** Medium; TL-03 and related role fixtures.

## DR-08 — Document DOCTOR workflow and verification evidence

- **Priority / baseline:** P2; NOT IMPLEMENTED.
- **Objective / requirements:** Provide a doctor role manual and evidence understandable by the assigned developer (DEL-03, TR-07/08).
- **Current implementation/evidence and exact missing functionality:** No completed doctor workflow exists to document as working.
- **Likely files:** Doctor role documentation under `docs/team-tasks/` or the approved role-manual location; source links to implemented pages/contracts.
- **Database impact:** None; documentation must not imply schema presence means persistence works.
- **API/dependencies:** DR-01–07; TL-10 report/evidence format.
- **Authorization/privacy and acceptance criteria:** Document only verified workflows; no credentials, secrets or real health data.
- **Required tests / definition of done:** Fresh-reader walkthrough, source/API references, exact test evidence and known limitations reviewed by Team Lead.
- **Estimated complexity / dependencies:** Small; implementation evidence.
