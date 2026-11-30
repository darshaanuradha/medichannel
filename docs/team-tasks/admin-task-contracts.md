# MediChannel ADMIN Task Contracts

**Primary owner:** Developer 4
**Requirements authority:** [Assignment specification](../assignment/assignment-specification.md)
**Ownership authority:** [Master team task allocation](master-team-task-allocation.md)

## Baseline

An initial ADMIN bootstrap service/runner exists. Public registration fixes the role to CUSTOMER. No ADMIN user/account-management controller, service, UI workflow, audit log implementation or ADMIN tests for healthcare privacy were found. The existing `/admin` pages are role-guarded shells with static/placeholder content. An initial bootstrap is not a general account-provisioning feature. Until AD-01 is implemented and approved, DOCTOR/MANAGER provisioning remains maintainer-assisted; no self-service or admin UI flow is established.

Every task below is owned by Developer 4. Its evidence field records current implementation and the exact gap; privacy/acceptance states acceptance criteria; tests/definition of done states verification; complexity/dependencies gives one estimate and named handoffs.

## AD-01 — Provision DOCTOR and MANAGER accounts through authorized administration

- **Priority / baseline:** P1; NOT IMPLEMENTED beyond initial ADMIN bootstrap.
- **Objective / requirements:** Let an authorized ADMIN create staff accounts with server-fixed DOCTOR or MANAGER role (FR-16, SEC).
- **Current implementation/evidence and exact missing functionality:** `AdminBootstrapService` provisions the initial ADMIN; no account-management API exists. Public registration must remain CUSTOMER-only.
- **Likely files:** Admin pages; new account-management controller/service/DTO and tests; shared identity integration owned by Team Lead; approved migration proposal only if required.
- **Database impact:** Existing user role/active fields may be reusable; any new account-provisioning field needs a reviewed migration. Do not edit V1–V5.
- **API/dependencies:** TL-01 approves request/response/status fields; TL-02 controls roles; no endpoint name is established. Initial ADMIN provisioning remains the existing bootstrap path; do not invent an ADMIN UI for self-bootstrap.
- **Authorization/privacy and acceptance criteria:** ADMIN-only backend authorization; reject role escalation and CUSTOMER creation through privileged endpoint unless separately required; secrets/temporary credentials never logged or returned beyond the approved one-time flow.
- **Required tests / definition of done:** Anonymous/CUSTOMER/MANAGER/DOCTOR denial, valid role creation, invalid role escalation, duplicate identity, password hashing and no plaintext credential logging.
- **Estimated complexity / dependencies:** Large; TL-01/02/03 and maintainer decisions on initial ADMIN provisioning.

## AD-02 — Manage account activation and lifecycle

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Allow authorized administration of user activation/deactivation and account search/listing required by FR-16.
- **Current implementation/evidence and exact missing functionality:** `users` schema has active/locked fields but no ADMIN query/action service or UI.
- **Likely files:** Admin users page, new admin service/controller/DTO/repository methods and tests.
- **Database impact:** Existing fields may be sufficient; account audit/history changes require TL-03 review and approved forward migration.
- **API/dependencies:** TL-01 approves list/search/pagination and self-deactivation/last-admin rules; TL-02 authorization; AD-01 account lifecycle.
- **Authorization/privacy and acceptance criteria:** ADMIN cannot access clinical content through user views; do not expose password hashes, JWTs, HMACs or ciphertext fields in account DTOs.
- **Required tests / definition of done:** Paging/search, activation/deactivation, self/last-admin safeguards if approved, audit event, role denial and no sensitive output tests.
- **Estimated complexity / dependencies:** Large; TL-01/02, AD-01.

## AD-03 — Implement approved staff password reset and first-login handling

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Support authorized account recovery for DOCTOR/MANAGER while preserving password and lockout security (FR-16, SEC).
- **Current implementation/evidence and exact missing functionality:** BCrypt and login lockout exist; no ADMIN password-reset/first-login workflow was found.
- **Likely files:** Admin account UI and new admin/auth service integration; shared authentication/password policy stays Team Lead-owned.
- **Database impact:** First-login/reset state may require a new field; do not assume one exists—TL-01/03 must approve semantics and migration.
- **API/dependencies:** TL-01/02 define reset credential lifecycle, one-time delivery and first-login behavior. Account provisioning AD-01.
- **Authorization/privacy and acceptance criteria:** ADMIN never learns existing passwords; reset credentials are random/temporary, safely delivered through an approved out-of-band flow, stored only as BCrypt, and forced to change if the approved contract requires it.
- **Required tests / definition of done:** Unauthorized reset denial, temporary token/password expiry/reuse, BCrypt verification, lockout interaction, generic error and secret/log redaction tests.
- **Estimated complexity / dependencies:** Large; TL-01/02, AD-01 and maintainer decision on delivery channel.

## AD-04 — Implement administrative audit and system overview

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Provide approved system-level administration/audit visibility (FR-17, SEC-10) while preserving clinical privacy.
- **Current implementation/evidence and exact missing functionality:** `audit_logs` exists in V2 only; no audit writer, immutable event policy, query API or dashboard exists.
- **Likely files:** Admin dashboard/reports; audit event interface/writer/query service and tests; module owners emit approved events; TL-02 defines shared privacy contract.
- **Database impact:** Existing audit table has limited metadata; retention/index/immutability needs review and may require a forward migration.
- **API/dependencies:** TL-01 defines event fields, filters, retention and pagination; TL-02 defines non-clinical allowed metadata; TL-03 migration review.
- **Authorization/privacy and acceptance criteria:** Audit records omit medical payload, credentials and tokens; ADMIN can view only permitted operational event metadata and must never read notes/prescriptions/reasons/chat.
- **Required tests / definition of done:** Event creation for required sensitive actions, tamper/immutability semantics as approved, safe field assertions, filtering/pagination, retention policy and role-denial tests.
- **Estimated complexity / dependencies:** Large; TL-01/02/03 and module event producers.

## AD-05 — Implement ADMIN frontend and role-safe management views

- **Priority / baseline:** P1; PARTIALLY IMPLEMENTED route shell; workflows NOT IMPLEMENTED.
- **Objective / requirements:** Complete user/account/audit/admin workflows without introducing clinical access (FR-16/17, TR-04).
- **Current implementation/evidence and exact missing functionality:** Admin dashboard, users, doctors and reports pages are placeholders/static; no admin API exists.
- **Likely files:** `frontend/app/(admin)/layout.tsx`, `frontend/app/(admin)/admin/**`, admin-owned forms/components and tests.
- **Database impact:** None; consumes approved account/audit APIs.
- **API/dependencies:** AD-01–04 contracts, TL-04 BFF, TL-06 shared UI. Doctor profile maintenance is MANAGER-owned; account provisioning is ADMIN-owned.
- **Authorization/privacy and acceptance criteria:** Role-gated UI and backend enforcement; account views exclude clinical and credential fields. Preserve existing route names.
- **Required tests / definition of done:** Browser flows for account administration and audit views; direct route/API denials, field errors/loading/empty/error states, responsive and accessibility checks.
- **Estimated complexity / dependencies:** Large; AD-01–04, TL-04/06.

## AD-06 — Verify ADMIN authorization, privacy and document workflows

- **Priority / baseline:** P0; NOT IMPLEMENTED for admin domain.
- **Objective / requirements:** Prove ADMIN account powers and restrictions, especially clinical-data denial (SEC-10, FR-16/17).
- **Current implementation/evidence and exact missing functionality:** Current tests cover bootstrap/auth configuration, not account management or healthcare-resource privacy.
- **Likely files:** `backend/src/test/`, `frontend/tests/`, admin role manual and assignment evidence.
- **Database impact:** Test fixtures only against an explicitly approved disposable database.
- **API/dependencies:** AD-01–05, TL-08 test matrix and TL-10 report format.
- **Authorization/privacy and acceptance criteria:** ADMIN may perform approved account/system actions but never read clinical notes, prescription, visit reason or chat; no test bypasses authorization.
- **Required tests / definition of done:** Role matrix for every admin operation, all clinical REST endpoints, STOMP paths, output DTOs, logs/errors, bootstrap and lifecycle boundaries; frontend direct-route tests. Record exact setup/action/expected/actual/result.
- **Estimated complexity / dependencies:** Large; AD-01–05 and approved integration-test environment.
