# MediChannel MANAGER Task Contracts

**Primary owner:** Developer 3
**Existing UI label:** STAFF (do not rename routes or roles without approval)
**Requirements authority:** [Assignment specification](../assignment/assignment-specification.md)
**Ownership authority:** [Master team task allocation](master-team-task-allocation.md)

## Baseline

Canonical backend role is `MANAGER`; current staff pages/layout are role-guarded and map to that role. The manager dashboard, appointments and patient page are static/placeholder. No manager domain API or service was found. V2 contains doctor, specialisation, room, session, notice, payment and feedback table definitions, but no JPA mappings or business workflows. Manager access to clinical notes/reasons/prescriptions/chat is prohibited.

Every task below is owned by Developer 3. Its evidence field records current implementation and the exact gap; privacy/acceptance states acceptance criteria; tests/definition of done states verification; complexity/dependencies gives one estimate and named handoffs.

## MN-01 — Manage doctor profiles, specialisations and rooms

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Maintain the reference data and doctor-facing details required for public discovery and session management (FR-01/12).
- **Current implementation/evidence and exact missing functionality:** V2 has `doctors`, `specialisations`, `rooms`; no mapped entities, manager UI or API exists.
- **Likely files:** Manager pages under `frontend/app/(staff)/staff/`; new backend controller/service/repository/DTO/entity; approved migration proposals.
- **Database impact:** Existing V2 tables are schema-only; mapping/constraints or indexes require TL-03 review and new migrations only if approved.
- **API/dependencies:** TL-01 defines fields, uniqueness, active/deactivated semantics and paging; TL-02 role checks; TL-03 schema review. Doctor public/read contract integrates with Developer 2 and CT-03.
- **Authorization/privacy and acceptance criteria:** Only MANAGER can maintain these records; public responses expose only approved doctor information, not user contact/medical data.
- **Required tests / definition of done:** Validation, duplicates, inactive records, role denial, public field-minimization, empty/loading/error UI and approved cache policy.
- **Estimated complexity / dependencies:** Large; TL-01/02/03/07.

## MN-02 — Manage sessions, schedule changes and cancellation

- **Priority / baseline:** P0; NOT IMPLEMENTED.
- **Objective / requirements:** Create/edit sessions, ensure schedule/room/doctor conflict rules, apply delays and cancellations, and notify affected customers (FR-12, BR-01/02/07/08, RT-04).
- **Current implementation/evidence and exact missing functionality:** No session entity/service/controller or manager flow. Existing schema requires `room_id` and does not encode the selected online-session and full status rules.
- **Likely files:** Manager session pages/forms; session service/controller/DTO/repository/entity and focused tests; approved migration proposal. Doctor transitions remain DR-02; shared events TL-05.
- **Database impact:** Session/room constraints and status storage are unresolved; any change must be an approved forward migration with existing-data and rollback analysis.
- **API/dependencies:** TL-01 approves session type, room nullability, overlap boundaries, status/cancellation policy, time zone and response contract; TL-03 approves schema; DR-03 defines booking interactions.
- **Authorization/privacy and acceptance criteria:** Only MANAGER can create/change/cancel operational sessions. Prevent overlapping doctor/room sessions using approved interval semantics. Preserve appointment/clinical history and never cascade-delete it. Publish approved cancellation/delay events only after commit.
- **Required tests / definition of done:** Exact overlap/boundary tests, physical/online room rules, timezone, cancellation with booked appointments, retention, authorization, event recipient tests and UI state tests.
- **Estimated complexity / dependencies:** Large; TL-01/03/05, DR-02/03.

## MN-03 — Implement reception check-in and payment recording

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Allow reception workflows for arrival/walk-in registration and record payment according to the assignment (FR-13, BR-08/11).
- **Current implementation/evidence and exact missing functionality:** Payment table exists only in schema; no payment/check-in controller, service, entity or UI. Assignment's minimum table list and schema payment cardinality require explicit reconciliation.
- **Likely files:** Manager reception/appointment pages; new service/controller/DTO/entity and approved migration proposal; tests.
- **Database impact:** Payment/cardinality/status and walk-in linkage need TL-01/TL-03 decisions before mappings or migrations.
- **API/dependencies:** TL-01 approves walk-in eligibility, check-in transitions, amount/method/status/partial payment rules; TL-03 resolves payment-table/cardinality and retention. Depends on DR-03 appointment core.
- **Authorization/privacy and acceptance criteria:** MANAGER can access operational/payment facts only, never reason for visit, notes, prescription or chat. Server validates payment and appointment ownership/status.
- **Required tests / definition of done:** Role denials, duplicate/partial payment semantics, amount bounds, valid check-in/status transitions, concurrent updates, audit and data-retention tests; UI errors/empty/loading states.
- **Estimated complexity / dependencies:** Large; TL-01/02/03, DR-03.

## MN-04 — Manage public notices and moderate feedback

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Publish public notices and review feedback under the assignment's approved moderation rules (FR-01/08/14).
- **Current implementation/evidence and exact missing functionality:** `notices` and `feedback` are schema only; no manager API/UI/service exists.
- **Likely files:** Manager notice/feedback pages; backend DTO/controller/service/repository/entity and tests; notice display integration with public/customer pages.
- **Database impact:** Existing V2 definitions require mappings; add/change constraints only by reviewed forward migration.
- **API/dependencies:** TL-01 approves publication/moderation states and exposed fields; CT-08 owns customer feedback submission; TL-04 BFF integration.
- **Authorization/privacy and acceptance criteria:** Never expose private appointment reasons or clinical records to the manager. Public feedback must be filtered by approved moderation state and safely rendered.
- **Required tests / definition of done:** Draft/publish/moderate state tests, content validation, unauthorized access, escaping/XSS-safe rendering, pagination and frontend state tests.
- **Estimated complexity / dependencies:** Medium; TL-01/02/04, CT-08.

## MN-05 — Build operational dashboards and reports

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Provide management summaries and reports required by FR-15 without exposing clinical content.
- **Current implementation/evidence and exact missing functionality:** Manager dashboard is static; no reports/aggregate services or APIs exist.
- **Likely files:** `frontend/app/(staff)/staff/dashboard/page.tsx`, appointment pages; new aggregate service/repository query/DTO and tests.
- **Database impact:** Read-only aggregates over approved domain data; any required index is subject to TL-03 review.
- **API/dependencies:** TL-01 approves metric definitions, date boundaries and pagination; depends on MN-01–03 and DR-03/DR-02 data.
- **Authorization/privacy and acceptance criteria:** Aggregates only; exclude visit reasons, clinical notes, prescriptions, chat and unnecessary identifying fields. Do not render static values as live.
- **Required tests / definition of done:** Aggregate correctness, time zone/range boundaries, authorization, no sensitive columns in response and empty/loading/error states.
- **Estimated complexity / dependencies:** Large; relevant domain data and TL-01/02.

## MN-06 — Implement MANAGER frontend workflows

- **Priority / baseline:** P1; PARTIALLY IMPLEMENTED shell; workflows NOT IMPLEMENTED.
- **Objective / requirements:** Deliver operational doctor/session/reception/notice/report workflows in the existing staff route shell (FR-12–15, TR-04).
- **Current implementation/evidence and exact missing functionality:** Existing routes are static or placeholders; no healthcare BFF operation exists.
- **Likely files:** `frontend/app/(staff)/layout.tsx`, `frontend/app/(staff)/staff/**`, manager-owned components/forms.
- **Database impact:** None; consumes approved APIs.
- **API/dependencies:** MN-01–05 contracts, TL-04 API/BFF, TL-06 shared UI; keep `STAFF` route names and canonical `MANAGER` identity unchanged.
- **Authorization/privacy and acceptance criteria:** Server/backend role guard on every action; no clinical content in list/detail/exports. Add field-level validation and loading/error/empty states.
- **Required tests / definition of done:** Browser flows for profile/session management, check-in/payment, notices/feedback and reports; direct URL/API denial and responsive/accessibility checks.
- **Estimated complexity / dependencies:** Large; MN-01–05, TL-04/06.

## MN-07 — Implement manager-side public-cache invalidation and privacy tests

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Integrate manager writes with approved public reference-data cache policy and prove manager clinical-data denial (TR-05, SEC).
- **Current implementation/evidence and exact missing functionality:** No doctor APIs, TTL/invalidation or manager authorization checks exist.
- **Likely files:** MN-01/MN-02 write services, shared cache integration points, manager backend/frontend tests.
- **Database impact:** None expected; invalidation occurs after committed writes and adds no schema.
- **API/dependencies:** TL-02 privacy policy and TL-07 cache headers/TTL; MN-01/02.
- **Authorization/privacy and acceptance criteria:** Invalidate only after committed doctor/specialisation/session changes; private management/customer responses remain no-store; MANAGER cannot read clinical values via REST or STOMP.
- **Required tests / definition of done:** Cache invalidation/expiry, no-store headers, all restricted clinical fields and indirect/export routes denied.
- **Estimated complexity / dependencies:** Medium; TL-02/05/07, MN-01/02.

## MN-08 — Verify and document MANAGER workflow

- **Priority / baseline:** P2; NOT IMPLEMENTED.
- **Objective / requirements:** Provide role manual and tested evidence for FR-12–15 and team contribution requirements.
- **Current implementation/evidence and exact missing functionality:** No manager workflow is implemented to document as working.
- **Likely files:** Manager role manual under approved docs location; role-owned tests and source links.
- **Database impact:** None.
- **API/dependencies:** MN-01–07; TL-08 and TL-10 evidence format.
- **Authorization/privacy and acceptance criteria:** Document only verified manager capabilities and explicitly state blocked/missing items; do not describe clinical access or unverified deployment.
- **Required tests / definition of done:** Reviewer follows the manual with synthetic data; checks show expected restrictions and actual test outputs.
- **Estimated complexity / dependencies:** Small; completed module evidence.
