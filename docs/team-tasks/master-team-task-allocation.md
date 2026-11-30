# MediChannel Master Team Task Allocation

**Status:** Proposed ownership and implementation contracts; no feature implementation is authorized by this document
**Requirements authority:** [Assignment specification](../assignment/assignment-specification.md)
**Evidence/status authority:** [Requirements traceability](../engineering/requirements-traceability.md)
**Branch context:** `dev` is the documented development branch. Maintainer review is required for its mismatch with the `develop` CI trigger.
**Deadline:** 5 December 2026

## Purpose and authority

This is the single source of truth for the current five-person, role-based task ownership:

1. Team Lead — shared contracts, architecture, authorization/privacy foundations, database coordination, integration and quality gates.
2. Developer 1 — CUSTOMER (patient-facing).
3. Developer 2 — DOCTOR.
4. Developer 3 — MANAGER (the existing UI may label this role STAFF).
5. Developer 4 — ADMIN.

The role contracts linked below contain task-level requirements, evidence, files, dependencies, acceptance criteria and verification. Each task has exactly one primary owner. Contributors may review or integrate another owner's work, but that does not transfer primary ownership. The older [team-work-allocation.md](../engineering/team-work-allocation.md) is retained unchanged as historical planning material; where its technical-area ownership conflicts with this role allocation, this master and its linked contracts govern current assignments.

This is a plan, not evidence that work is implemented. No source, test, migration, CI/CD, deployment, infrastructure or database changes were made as part of preparing it.

## Evidence baseline

Verified from repository sources and existing documentation:

- The backend has health, authentication and CRUD-demo layers. Its 36 production Java files include no MediChannel domain controller/service/repository/entity mappings beyond `User`, `RevokedToken` and `CrudTestRecord`; the 14 backend test files focus on auth/security/configuration/CRUD context, not healthcare workflows.
- Five Flyway migrations exist: V1 CRUD-demo table, V2 domain schema snapshot, V3 canonical user-role constraint, V4 lock expiry, and V5 revoked tokens. V2 defines 14 domain tables and 11 explicit indexes. `database/schema.sql` is a standalone V2-style snapshot, not proof that the domain is mapped or deployed.
- V2 and the standalone schema still use legacy role values, require a room for every session, and use appointment/session states that do not match all selected assignment rules. Do not edit V1–V5 or infer deployed database state.
- Frontend App Router role areas and server-side role guards exist, but many healthcare pages are placeholders or static dashboards. The patient profile page returns `null`. The shared BFF allowlist currently covers auth and the CRUD demonstration; no healthcare API contract is established.
- Frontend test files cover BFF/auth/CRUD routes only. No healthcare browser-flow, domain API, database migration, or STOMP behavior is currently evidenced by tests.
- No STOMP broker/handlers or healthcare endpoints were found. A declared WebSocket dependency is not an implemented realtime feature.
- Public registration creates `CUSTOMER`. The existing bootstrap is for the initial `ADMIN`; there is no ADMIN account-management feature for provisioning DOCTOR/MANAGER accounts.

Evidence was inspected in `backend/src/main/java/com/medichannel/backend/`, `backend/src/test/`, `backend/src/main/resources/db/migration/`, `database/schema.sql`, `frontend/app/`, `frontend/lib/`, `frontend/tests/`, the assignment, traceability, architecture/current-state/roadmap/decision documents, and the existing CUSTOMER contract. This is source inspection only; no tests, builds, services, database connections, migrations, or deployment were run.

## Mandatory contract and safety gates

- Treat assignment requirements as the target and current code as implementation evidence. Do not claim a route, mock page, table, dependency, or documentation statement proves working behavior.
- Do not invent healthcare API paths, DTO names/fields, pagination shapes, error envelopes, WebSocket destinations, or JWT/STOMP handoff. Team Lead owns contract approval before implementation; dependent tasks remain blocked until decisions are recorded.
- Backend authorization is authoritative. Never trust a browser-supplied CUSTOMER ID. A CUSTOMER can access only their own protected records. MANAGER and ADMIN must not read clinical notes, prescriptions, visit reasons or chat. Every REST and STOMP operation must enforce role and resource authorization.
- Preserve `CUSTOMER`, `DOCTOR`, `MANAGER`, `ADMIN` as canonical roles. Keep existing `/patient` and `/staff` route labels unless separately approved; do not silently rename roles or routes.
- Never edit an existing migration as a shortcut. Module owners may propose new ordered migrations only after Team Lead review and the required approval. Migration execution and destructive database work are separate approval-gated actions. Never point development at production.
- Use only synthetic records. Do not log personal/medical content, credentials, JWTs, or secrets.
- Preserve GitHub Actions, AWS/EC2, Nginx, systemd, host settings, and deployment targets. Deployment implementation is out of this task allocation; live verification requires explicit authorization and verified prerequisites.

## Contract index and task register

Priority: **P0** = cross-module blocker/security; **P1** = required core assignment workflow; **P2** = dependent completion/deliverable.
Status is the source-inspected baseline, not a completion claim.

| ID | Primary owner | Task | Priority | Baseline status | Dependencies |
|---|---|---|---|---|---|
| [TL-01](team-lead-task-contracts.md#tl-01--approve-cross-module-api-and-business-contracts) | Team Lead | Approve cross-module API and business contracts | P0 | BLOCKED | Maintainer/instructor decisions where specified |
| [TL-02](team-lead-task-contracts.md#tl-02--complete-shared-identity-authorization-and-privacy-foundations) | Team Lead | Complete shared identity, authorization and privacy foundations | P0 | PARTIALLY IMPLEMENTED | TL-01; security/design review |
| [TL-03](team-lead-task-contracts.md#tl-03--coordinate-domain-schema-and-migration-readiness) | Team Lead | Coordinate schema and migration readiness | P0 | PARTIALLY IMPLEMENTED | TL-01; human approval before migration execution |
| [TL-04](team-lead-task-contracts.md#tl-04--govern-the-shared-bff-and-api-integration-boundary) | Team Lead | Govern shared BFF/API integration boundary | P0 | PARTIALLY IMPLEMENTED | TL-01, TL-02 |
| [TL-05](team-lead-task-contracts.md#tl-05--establish-secure-stomp-and-realtime-contracts) | Team Lead | Establish secure STOMP and realtime contracts | P0 | NOT IMPLEMENTED | TL-01, TL-02 |
| [TL-06](team-lead-task-contracts.md#tl-06--maintain-shared-ui-and-accessibility-foundations) | Team Lead | Maintain shared UI and accessibility foundations | P1 | PARTIALLY IMPLEMENTED | Approved role contracts |
| [TL-07](team-lead-task-contracts.md#tl-07--set-cross-cutting-performance-and-cache-policy) | Team Lead | Set performance and cache policy | P1 | NOT IMPLEMENTED | TL-01; domain read/write owners |
| [TL-08](team-lead-task-contracts.md#tl-08--coordinate-integration-security-and-test-evidence) | Team Lead | Coordinate integration, security and test evidence | P0 | PARTIALLY IMPLEMENTED | All module tasks as they become testable |
| [TL-09](team-lead-task-contracts.md#tl-09--preserve-delivery-workflow-and-escalate-maintainer-decisions) | Team Lead | Preserve delivery workflow and escalate maintainer decisions | P1 | NEEDS VERIFICATION | Maintainer/course decisions |
| [TL-10](team-lead-task-contracts.md#tl-10--coordinate-assignment-evidence-and-release-readiness) | Team Lead | Coordinate assignment evidence and release readiness | P2 | NOT IMPLEMENTED | Feature/test evidence; external submission information |
| [CT-01](customer-task-contracts.md#ct-01--complete-customer-registration-contract) | Developer 1 | Complete CUSTOMER registration | P1 | PARTIALLY IMPLEMENTED | TL-01/02/03 |
| [CT-02](customer-task-contracts.md#ct-02--implement-customer-profile-view-and-update) | Developer 1 | Customer-owned profile view/update | P1 | NOT IMPLEMENTED | CT-01, TL-01/02/03 |
| [CT-03](customer-task-contracts.md#ct-03--implement-public-doctor-discovery-and-session-availability) | Developer 1 | Public doctor/session discovery experience | P1 | NOT IMPLEMENTED | MN-01/02, DR-01, TL-01/04 |
| [CT-04](customer-task-contracts.md#ct-04--implement-secure-appointment-booking) | Developer 1 | CUSTOMER appointment booking experience | P1 | NOT IMPLEMENTED | CT-01/03, DR-03, TL-01/04 |
| [CT-05](customer-task-contracts.md#ct-05--implement-customer-appointment-history-and-live-queue-view) | Developer 1 | Customer appointment history/queue view | P1 | NOT IMPLEMENTED | DR-02/03, TL-01/04/05 |
| [CT-06](customer-task-contracts.md#ct-06--implement-customer-appointment-cancellation) | Developer 1 | Customer cancellation experience | P1 | NOT IMPLEMENTED | DR-03, MN-02, TL-01/04 |
| [CT-07](customer-task-contracts.md#ct-07--implement-secure-online-consultation-join) | Developer 1 | Customer consultation join | P1 | NOT IMPLEMENTED | DR-04, TL-02/05 |
| [CT-08](customer-task-contracts.md#ct-08--implement-post-visit-summary-and-feedback) | Developer 1 | Customer record/feedback experience | P1 | NOT IMPLEMENTED | DR-04, MN-04, TL-02/04 |
| [CT-09](customer-task-contracts.md#ct-09--implement-customer-in-app-notifications) | Developer 1 | Customer in-app notifications | P1 | NOT IMPLEMENTED | MN-02, DR-02/04, TL-05 |
| [CT-10](customer-task-contracts.md#ct-10--replace-static-customer-dashboard) | Developer 1 | Replace static CUSTOMER dashboard | P2 | PARTIALLY IMPLEMENTED (static shell only) | CT-04/05/09, TL-01/04 |
| [CT-11](customer-task-contracts.md#ct-11--verify-postgresql-login-lockout-and-jwt-revocation) | Developer 1 | CUSTOMER auth integration verification | P0 | PARTIALLY IMPLEMENTED; persistence/concurrency not evidenced | TL-02/08; approved disposable DB |
| [CT-12](customer-task-contracts.md#ct-12--implement-customer-realtime-queue-and-availability-client-integration) | Developer 1 | CUSTOMER realtime queue/availability client | P0 | NOT IMPLEMENTED | DR-02/03, TL-05 |
| [DR-01](doctor-task-contracts.md#dr-01--deliver-doctor-schedule-and-patient-list-workflow) | Developer 2 | Doctor schedule and patient list | P1 | NOT IMPLEMENTED | TL-01/02/03, MN-01/02 |
| [DR-02](doctor-task-contracts.md#dr-02--implement-doctor-queue-and-appointment-state-actions) | Developer 2 | Doctor queue and appointment transitions | P1 | NOT IMPLEMENTED | TL-01/03/05, MN-02, DR-03 |
| [DR-03](doctor-task-contracts.md#dr-03--build-transactional-appointment-allocation-engine) | Developer 2 | Transactional appointment allocator | P0 | NOT IMPLEMENTED | TL-01/03, MN-02 |
| [DR-04](doctor-task-contracts.md#dr-04--implement-consultation-clinical-record-and-private-online-chat) | Developer 2 | Consultation, clinical record and private chat | P1 | NOT IMPLEMENTED | TL-01/02/03/05, DR-02/03 |
| [DR-05](doctor-task-contracts.md#dr-05--build-the-doctor-frontend-workflows) | Developer 2 | Doctor frontend workflows | P1 | PARTIALLY IMPLEMENTED (shell only) | DR-01–04, TL-04/06 |
| [DR-06](doctor-task-contracts.md#dr-06--verify-doctor-domain-behavior-and-role-privacy) | Developer 2 | Doctor domain/privacy test suite | P0 | NOT IMPLEMENTED | DR-01–05, TL-08 |
| [DR-07](doctor-task-contracts.md#dr-07--supply-fictional-doctor-session-and-appointment-fixtures) | Developer 2 | Fictional doctor, session and appointment fixtures | P2 | NOT IMPLEMENTED | TL-03; role fixtures |
| [DR-08](doctor-task-contracts.md#dr-08--document-doctor-workflow-and-verification-evidence) | Developer 2 | Doctor workflow manual/evidence | P2 | NOT IMPLEMENTED | DR-01–07, TL-10 |
| [MN-01](manager-task-contracts.md#mn-01--manage-doctor-profiles-specialisations-and-rooms) | Developer 3 | Doctor profiles, specialisations and rooms | P1 | NOT IMPLEMENTED | TL-01/02/03/07 |
| [MN-02](manager-task-contracts.md#mn-02--manage-sessions-schedule-changes-and-cancellation) | Developer 3 | Sessions, schedule changes and cancellation | P0 | NOT IMPLEMENTED | TL-01/03/05, DR-02/03 |
| [MN-03](manager-task-contracts.md#mn-03--implement-reception-check-in-and-payment-recording) | Developer 3 | Reception check-in and payment | P1 | NOT IMPLEMENTED | TL-01/02/03, DR-03 |
| [MN-04](manager-task-contracts.md#mn-04--manage-public-notices-and-moderate-feedback) | Developer 3 | Public notices and feedback moderation | P1 | NOT IMPLEMENTED | TL-01/02/04, CT-08 |
| [MN-05](manager-task-contracts.md#mn-05--build-operational-dashboards-and-reports) | Developer 3 | Operational dashboards and reports | P1 | NOT IMPLEMENTED | TL-01/02; MN-01–03; DR-02/03 |
| [MN-06](manager-task-contracts.md#mn-06--implement-manager-frontend-workflows) | Developer 3 | MANAGER frontend workflows | P1 | PARTIALLY IMPLEMENTED (shell only) | MN-01–05, TL-04/06 |
| [MN-07](manager-task-contracts.md#mn-07--implement-manager-side-public-cache-invalidation-and-privacy-tests) | Developer 3 | Manager cache invalidation/privacy tests | P1 | NOT IMPLEMENTED | TL-02/05/07, MN-01/02 |
| [MN-08](manager-task-contracts.md#mn-08--verify-and-document-manager-workflow) | Developer 3 | Manager workflow manual/evidence | P2 | NOT IMPLEMENTED | MN-01–07, TL-08/10 |
| [AD-01](admin-task-contracts.md#ad-01--provision-doctor-and-manager-accounts-through-authorized-administration) | Developer 4 | Authorized DOCTOR/MANAGER account provisioning | P1 | PARTIALLY IMPLEMENTED (initial ADMIN bootstrap only) | TL-01/02/03 |
| [AD-02](admin-task-contracts.md#ad-02--manage-account-activation-and-lifecycle) | Developer 4 | Account activation and lifecycle | P1 | NOT IMPLEMENTED | TL-01/02, AD-01 |
| [AD-03](admin-task-contracts.md#ad-03--implement-approved-staff-password-reset-and-first-login-handling) | Developer 4 | Staff password reset/first login | P1 | NOT IMPLEMENTED | TL-01/02, AD-01 |
| [AD-04](admin-task-contracts.md#ad-04--implement-administrative-audit-and-system-overview) | Developer 4 | Administrative audit/system overview | P1 | NOT IMPLEMENTED | TL-01/02/03; module event producers |
| [AD-05](admin-task-contracts.md#ad-05--implement-admin-frontend-and-role-safe-management-views) | Developer 4 | ADMIN frontend workflows | P1 | PARTIALLY IMPLEMENTED (shell only) | AD-01–04, TL-04/06 |
| [AD-06](admin-task-contracts.md#ad-06--verify-admin-authorization-privacy-and-document-workflows) | Developer 4 | ADMIN authorization/privacy tests and manual | P0 | NOT IMPLEMENTED | AD-01–05, TL-08/10 |

The CUSTOMER file retains the detailed CT-01–CT-12 contracts. Its ownership notes clarify that Developer 1 owns the CUSTOMER experience, not shared STOMP security or the Doctor-owned appointment allocator.

## Assignment traceability and completeness

| Requirement area | Owner task coverage |
|---|---|
| FR-01 discovery, notices and public session availability | CT-03, MN-04, TL-01, TL-05 |
| FR-02 registration/login | CT-01, CT-11, TL-02, AD-03 |
| FR-03 customer profile | CT-02 |
| FR-04 booking | CT-04, DR-03 |
| FR-05 history/queue | CT-05, DR-02, MN-05 |
| FR-06 cancellation | CT-06, DR-03, MN-02 |
| FR-07 online consultation | CT-07, DR-04, TL-05 |
| FR-08 visit record and feedback | CT-08, DR-04, MN-04 |
| FR-09 notifications | CT-09, MN-02, TL-05 |
| FR-10 doctor schedule/patient list | DR-01 |
| FR-11 doctor queue/session actions | DR-02 |
| FR-12 doctor/session configuration | MN-01, MN-02 |
| FR-13 reception/check-in/payment | MN-03 |
| FR-14 notices and feedback moderation | MN-04 |
| FR-15 management dashboard/reports | MN-05 |
| FR-16 user/account administration | AD-01, AD-02, AD-03 |
| FR-17 audit/system administration | AD-04, AD-05 |
| BR-01/02 sessions, cutoff and conflict checks | MN-02, DR-03, TL-01 |
| BR-03–06 booking sequence, uniqueness, cutoffs and estimate | DR-03, CT-04, TL-03 |
| BR-07 cancellation and retained history | CT-06, DR-03, MN-02, TL-03 |
| BR-08 appointment/session transitions | DR-02, MN-02, MN-03, TL-01 |
| BR-09 online room and privacy | DR-04, CT-07, TL-05 |
| BR-10 field validation and unique identifiers | CT-01, CT-02, AD-03, TL-02 |
| BR-11 data retention, money and time semantics | TL-01, TL-03, DR-04, MN-03 |
| RT-01 queue updates | DR-02, CT-05, TL-05 |
| RT-02 availability updates | DR-03, CT-03, CT-12, TL-05 |
| RT-03 private consultation chat | DR-04, CT-07, TL-05 |
| RT-04 event notifications | CT-09, MN-02, TL-05 |
| SEC-01–SEC-10 authentication, role authorization, ownership, encryption/HMAC, secrets, safe logs, transport and audit privacy | TL-02/04/05; role-specific implementation and denial tests in every module; AD-04 audit |
| Database/migrations/ERD/seed data | TL-03; module-owned data mapping and synthetic fixtures in CT/DR/MN/AD tasks |
| API layering, DTOs, validation, status/error behavior, pagination | TL-01, TL-04; module API implementation in each role contract |
| Frontend role flows, responsive UI, validation and accessibility | TL-06; role pages and form behavior in CT/DR/MN/AD tasks |
| Caching, no-store for private data, compression/performance | TL-07; manager write invalidation in MN-07 |
| Assignment 30-case test evidence | TL-08; module-specific tests in CT, DR-06, MN-07 and AD-06 |
| TR-01 approved stack restrictions | TL-01 and all module owners; keep Next.js, Spring Boot REST/WebSockets and PostgreSQL |
| TR-06 Section 15 deployment target and live verification | TL-09 escalation; TL-10 evidence; no deployment change without explicit authorization |
| TR-07 genuine branch/PR/commit and team contribution requirements | TL-09 maintainer workflow; TL-10 contribution evidence; each owner documents only their own work |
| TR-08 synthetic data, acknowledgements and AI disclosure | TL-10 coordinates; every role uses only synthetic data and records sources/tools as required |
| CI/deployment constraints and branch discrepancy | TL-09 only; maintainer escalation, no workflow/config edits |
| DEL-01–DEL-05 report, role accounts, manuals, peer assessment and submission evidence | TL-10 coordinates; each role supplies verified feature/test evidence |
| PRES-01/02 timed presentation and live demo | TL-10 coordinates; role owners demonstrate only verified behavior |

## Dependencies and implementation sequence

### Gate 0 — ownership, decisions and baseline

1. Team Lead confirms tasks and convenes required maintainer/instructor decisions.
2. TL-01 approves request/response semantics, role and state vocabulary, status/error behavior, pagination, money/time rules and ownership boundaries. Exact URLs/DTO names remain proposed until approval.
3. TL-02 documents the authentication, backend resource authorization, privacy, encryption/HMAC, error/logging and browser/BFF boundary. No security control may be weakened to unblock tests.
4. TL-03 resolves the schema conflicts and migration rollout/recovery plan. New migrations are not executed until separately approved.
5. TL-05 approves STOMP handshake, destinations, event payloads, per-message authorization and reconnect behavior before realtime implementation.

Test planning, source review, documentation and synthetic test-fixture design may proceed while contracts are being resolved. Feature code that relies on an unresolved contract stays blocked.

### Gate 1 — parallel role foundations

After the relevant TL-01/TL-02/TL-03 decisions: Developer 1 can build customer identity/profile foundations; Developer 2 can map doctor/appointment/consultation domain behavior; Developer 3 can build reference data/session management; Developer 4 can build account administration. New migrations must be reviewed together and preserve domain ownership.

### Gate 2 — integrated customer and operations flows

Manager session configuration (MN-01/MN-02) and Doctor appointment engine (DR-03) provide the data/service foundations consumed by CUSTOMER discovery and booking (CT-03/CT-04). Then implement appointment history/cancellation, reception check-in, queue transitions and the role-specific UIs. Do not duplicate allocator or state-machine logic in controllers or frontend code.

### Gate 3 — consultation, realtime and administration

DR-04 and TL-05 establish the secure consultation/realtime foundations; CT-07/CT-09/CT-12 consume customer-safe events. Implement feedback/reporting/admin audit only against approved data contracts and never expose clinical content to MANAGER or ADMIN.

### Gate 4 — verification and submission evidence

Each owner adds focused tests with their behavior. TL-08 coordinates the complete test matrix, cross-role denial checks, concurrency and database integration evidence, plus the assignment's minimum 30 documented cases. TL-10 coordinates the final report, manuals, synthetic demo and submission checklist. Do not mark unrun checks as passed.

## Shared-file ownership boundaries

| Shared surface | Primary owner | Module owner boundaries |
|---|---|---|
| `backend/.../config/SecurityConfig.java`, JWT configuration/services/filter, global error policy | Team Lead | Role developers request policy/contracts; do not weaken or independently redefine shared security |
| `frontend/lib/server-bff.ts`, `auth-contract.ts`, `server-auth.ts`, shared API helper and BFF allowlist | Team Lead | Role developers own their pages/client integration; new paths/payloads require approved contract |
| Shared STOMP authentication/interceptors/configuration | Team Lead | Developer 1 customer consumer; Developer 2 doctor/consultation events; Developer 3 operational events |
| Existing Flyway V1–V5 | Immutable history | No owner may edit; Team Lead reviews new ordered proposals; domain owner authors only after approval |
| `database/schema.sql`, ERD reconciliation and migration inventory | Team Lead | Module owners supply verified domain changes and synthetic fixtures |
| `frontend/components/common/`, navigation and common interaction/accessibility patterns | Team Lead | Role developers own role-specific pages and reusable role-domain components |
| Customer files and contracts | Developer 1 | Shared security/API/STOMP behavior remains Team Lead; booking engine Doctor-owned |
| Doctor appointments/consultations | Developer 2 | Customer client is Developer 1; manager session operations are Developer 3 |
| Manager profile/session/reception/reporting flows | Developer 3 | Doctor state/consultation behavior is Developer 2; privacy foundation Team Lead |
| Admin account/audit/UI files | Developer 4 | Shared identity/security/audit contracts require Team Lead coordination |
| GitHub Actions, deploy scripts, AWS/Nginx/systemd and server configuration | Protected; maintainer only | Read-only inspection/escalation by Team Lead; no developer changes in this plan |

## Decisions and external blockers

| Decision/blocker | Required owner | Do not assume |
|---|---|---|
| Exact REST paths, request/response fields, pagination/error envelope | Team Lead with maintainer approval | Do not promote the CUSTOMER contract's proposed examples to established API |
| Legacy patient/staff persisted role migration and UI naming | Team Lead/maintainer | Canonical backend roles do not authorize silent legacy data conversion or route rename |
| Session room nullability, online session shape, lifecycle/status values | Team Lead plus Doctor/Manager owners | Existing V2 constraints are not the approved final schema |
| Payment table/cardinality/statuses and retention | Team Lead/Manager owner | Do not infer one payment vs multiple or alter existing data |
| Booking transaction/sequence allocation, cancellation and history rules | Doctor owner with Team Lead approval | Never allocate numbers in a racy frontend/controller path |
| Asia/Colombo cutoff/time conversion and estimate formula | Team Lead and Doctor/Manager owners | Do not use server-local timezone or approximate the required formula |
| STOMP cookie/token handoff, destinations, retry/reconnect | Team Lead | Dependency presence is not a protocol |
| Doctor/Manager provisioning before account-management delivery | Maintainer/Team Lead | Public registration remains CUSTOMER-only; do not invent an ADMIN UI |
| `dev` vs `develop` CI trigger and branch policy | Maintainer, coordinated by Team Lead | Do not edit workflow or change branches |
| Section 15 deployment target vs DEP-002/DOCX conflict | User decision already recorded; maintainer verification remains external | Preserve both assignment sources; do not alter deployment configuration |
| PostgreSQL integration-test target and migration approval | Maintainer/Team Lead | No production/shared DB use, connection, migration or reset without explicit authorization |
| Commit contribution, role accounts, live URLs, report/presentation | Team/course | Do not manufacture commits or claim unverified deployment/submission status |

## Testing and definition of complete allocation

- Every role contract requires backend service/controller authorization tests, frontend role-flow tests, field validation and relevant empty/loading/error states.
- Critical cross-cutting tests include CUSTOMER ownership, MANAGER/ADMIN clinical-data denial, role escalation, exact business-rule boundaries, concurrent last-slot bookings, no number reuse, booking/cancellation history, room/session overlaps, Asia/Colombo boundaries, encrypted values/HMAC/password behavior, STOMP subscription/message denial, reconnect, safe logs/errors and migration/entity consistency.
- Record setup, action, expected and actual result, and pass/fail for the assignment's 30+ test cases. Test data must be synthetic.
- Complete allocation means every in-scope assignment requirement is mapped above, every task appears once in this register with one owner, each role contract has acceptance/verification conditions, and cross-owner handoffs are explicit. It does not mean any feature is complete.
- No application tests/builds were run for this planning deliverable. A documentation diff check and link review are the only applicable verification steps.
