# MediChannel Team Lead Task Contracts

**Primary owner:** Team Lead
**Scope:** Shared contracts, architecture, security/privacy foundations, database coordination, integration and quality gates. Role-specific feature implementation remains with the assigned developer.
**Requirements authority:** [Assignment specification](../assignment/assignment-specification.md)
**Ownership authority:** [Master team task allocation](master-team-task-allocation.md)

The current source is a partial health/auth/CRUD foundation, not a completed healthcare system. These proposed tasks do not authorize application, migration, deployment or infrastructure changes by themselves.

Every task below is owned by the Team Lead. Its evidence field records current implementation and the exact gap; privacy/acceptance states acceptance criteria; tests/definition of done states verification; complexity/dependencies gives one estimate and named handoffs.

## TL-01 — Approve cross-module API and business contracts

- **Priority / baseline:** P0; BLOCKED on material decisions.
- **Objective / requirements:** Define compatible API/business boundaries for FR-01–FR-17, BR-01–BR-11 and TR-03 without inventing unspecified behavior.
- **Current implementation/evidence and exact missing functionality:** Only health, auth and CRUD-demo paths are confirmed. The BFF allowlist covers auth/CRUD; there are no domain controllers or DTOs. Error envelope, pagination shape, domain URLs, profile field names and state transitions need approval.
- **Likely files:** `docs/engineering/decision-log.md`, `docs/engineering/requirements-traceability.md`, role contracts, `backend/src/main/java/com/medichannel/backend/dto/`, `backend/src/main/java/com/medichannel/backend/controller/`, `frontend/lib/server-bff.ts`, `frontend/lib/api.ts`.
- **Database impact:** None directly; approved domain semantics may later require reviewed module-owned migrations.
- **API/dependencies:** Existing auth/health/CRUD contracts only. Gather decisions before role developers write new healthcare contracts; proposed paths in CUSTOMER task contracts remain examples, not confirmed routes.
- **Authorization/privacy and acceptance criteria:** Backend owns authorization and resource ownership; no user-supplied customer identifier can establish access. Define safe status/error behavior without exposing sensitive data.
- **Acceptance / verification:** Approved, versioned cross-role contract states request/response semantics, required validation, statuses, pagination, timezone/money rules and ownership. Traceability maps each field/operation to an assignment ID. Review with maintainer/team and API contract tests once implemented.
- **Required tests / definition of done:** Add contract tests with the owning modules; no implementation is considered done from a document alone.
- **Estimated complexity / dependencies:** Large; requires maintainer/team decisions on state/schema/API ambiguities.

## TL-02 — Complete shared identity, authorization and privacy foundations

- **Priority / baseline:** P0; PARTIALLY IMPLEMENTED.
- **Objective / requirements:** Provide a secure common identity/session and authorization model for the four canonical roles, customer ownership, privacy boundaries, encryption/HMAC and safe errors/logging (FR-02, BR-10, SEC-01–SEC-10).
- **Current implementation/evidence and exact missing functionality:** JWT, BCrypt, email encryption/HMAC, registration, login lockout, revocation and initial ADMIN bootstrap have code/tests. Domain authorization, customer-owned resource rules, full required-field encryption, healthcare field protection, ADMIN/MANAGER clinical-data denial, account lifecycle and WebSocket policy are not implemented. Existing JWT names and loading must be traced and preserved, not guessed.
- **Likely files:** `backend/src/main/java/com/medichannel/backend/config/`, `security/`, `service/`, `dto/`, `exception/`; `frontend/lib/auth-contract.ts`, `server-auth.ts`, `auth-client.ts`; auth BFF route/tests.
- **Database impact:** Existing auth-related V1/V3–V5 schema is present; any new identity/credential field needs an approved forward migration. Never edit existing migrations.
- **API/dependencies:** TL-01 defines contracts. Existing role names are `CUSTOMER`, `DOCTOR`, `MANAGER`, `ADMIN`; public registration is CUSTOMER-only. Initial ADMIN bootstrap is not ADMIN account management.
- **Authorization/privacy and acceptance criteria:** Backend authorization on every protected REST resource; ownership from authenticated principal; MANAGER/ADMIN never receive clinical notes, prescriptions, visit reasons or chat. Keep BCrypt, AES-256-GCM with per-value random IV, separate HMAC-SHA256 lookup hashes, HTTP-only/Secure cookie policy, validation and safe errors. Do not weaken CSRF/auth controls.
- **Acceptance / verification:** Role/resource matrix is implemented and independently tested; sensitive fields have required at-rest protections; secrets remain environment-injected; logs/errors exclude private values. Verify owner/non-owner and all-role access through API tests.
- **Required tests / definition of done:** JWT expiry/revocation, registration role fixation, auth boundaries, password/hash, encryption/HMAC, safe logging/error, CSRF/cookie and resource-owner denial tests. Security review documents results.
- **Estimated complexity / dependencies:** Large; TL-01, security decisions and reviewed migration/data impact where required.

## TL-03 — Coordinate domain schema and migration readiness

- **Priority / baseline:** P0; PARTIALLY IMPLEMENTED schema snapshot with unresolved conflicts.
- **Objective / requirements:** Keep JPA mappings, new forward migrations, standalone schema, constraints, indexes, ERD and synthetic seed plan consistent with TR-02 and BR-01–BR-11.
- **Current implementation/evidence and exact missing functionality:** V1–V5 exist; only CRUD/User/RevokedToken entities are mapped. V2 contains the domain snapshot; V3 canonicalizes role values; V2 and `database/schema.sql` differ from selected role, online-room and status semantics. Payment semantics/history need confirmation; no domain seed workflow is evidenced.
- **Likely files:** `backend/src/main/resources/db/migration/` (new files only after approval), `database/schema.sql`, `docs/ER.png`, `backend/src/main/java/com/medichannel/backend/entity/`, module migration proposals.
- **Database impact:** This is the cross-domain schema/migration coordination task; all changes are proposed only, forward-only, reviewed and approval-gated.
- **API/dependencies:** TL-01 and role owners supply approved semantics. Each module owns its domain mapping proposal; this task owns cross-domain review/reconciliation.
- **Authorization/privacy and acceptance criteria:** Apply ownership FKs, least data, encryption-compatible column design, constraints, retention and no real-person seed data. Never print secrets or connect to a DB as part of this contract.
- **Acceptance / verification:** A reviewed forward-only migration plan includes existing-data impact, compatibility/rollout/recovery; JPA mappings and standalone schema reconcile; constraints/indexes/ERD/fictional seed coverage are checked against assignment. V1–V5 remain unchanged.
- **Required tests / definition of done:** Migration/entity validation and constraint/seed tests against a separately approved disposable database; execution requires separate human approval. Document unrun/blocked items.
- **Estimated complexity / dependencies:** Large; TL-01, all relevant module proposals and explicit migration approval.

## TL-04 — Govern the shared BFF and API integration boundary

- **Priority / baseline:** P0; PARTIALLY IMPLEMENTED.
- **Objective / requirements:** Preserve one shared API path and secure Next.js BFF boundary for the role workflows (TR-03, TR-04, SEC).
- **Current implementation/evidence and exact missing functionality:** `frontend/lib/api.ts` and `server-bff.ts` exist; the BFF allowlist is limited to auth/CRUD demonstration routes. Healthcare route/payload forwarding and error mappings are not established.
- **Likely files:** `frontend/lib/server-bff.ts`, `api.ts`, `auth-client.ts`, `auth-contract.ts`, `server-auth.ts`, `frontend/app/api/v1/`, focused tests.
- **Database impact:** None; this task changes only the approved application integration boundary.
- **API/dependencies:** TL-01 approves each operation first. Role developers own UI calls and role-specific tests; Team Lead owns shared forwarding/auth/error policy.
- **Authorization/privacy and acceptance criteria:** Do not forward credentials/tokens to an unapproved origin or expose secrets in browser bundles. Keep backend authorization authoritative and preserve CSRF/cookie protections.
- **Acceptance / verification:** Approved operations are narrowly allowlisted, typed and tested; unapproved routes fail safely; no duplicate API helpers or invented response shapes; private responses are not cached.
- **Required tests / definition of done:** BFF allowlist, forwarding, status/error, auth/CSRF, request validation and no-store tests; update API integration guidance.
- **Estimated complexity / dependencies:** Large; TL-01 and TL-02.

## TL-05 — Establish secure STOMP and realtime contracts

- **Priority / baseline:** P0; NOT IMPLEMENTED.
- **Objective / requirements:** Define and coordinate RT-01–RT-04 and the assignment requirement to authorize every WebSocket subscription/message.
- **Current implementation/evidence and exact missing functionality:** A dependency is declared, but no broker, handler, destination, auth handoff or client exists. Cookie/JWT handoff, destinations, payloads, reconnect and error semantics are unresolved.
- **Likely files:** New backend WebSocket configuration/interceptors/publishers under `backend/src/main/java/com/medichannel/backend/config/`, `security/` and `service/`; customer/doctor/manager client consumers; relevant tests.
- **Database impact:** No schema is assumed. Persisted notifications or event history require a separate approved data decision and migration.
- **API/dependencies:** TL-01 and TL-02. Publish approved destinations and event schemas before client/server modules integrate.
- **Authorization/privacy and acceptance criteria:** Authenticate connection and authorize each subscribe/send; enforce owner/role/appointment scope; no clinical payload to MANAGER/ADMIN; WSS in production. No guessed token handoff.
- **Acceptance / verification:** Queue, availability, private chat and notifications have approved schemas; unauthorized users receive no data; reconnect does not cross identities or replay stale/private events.
- **Required tests / definition of done:** STOMP connection/subscription/message denial, ownership, payload bounds, reconnect, retry/duplicate handling and approved deployment WSS tests. Deployment verification requires explicit authorization.
- **Estimated complexity / dependencies:** Large; TL-01/TL-02 and role-domain event producers.

## TL-06 — Maintain shared UI and accessibility foundations

- **Priority / baseline:** P1; PARTIALLY IMPLEMENTED.
- **Objective / requirements:** Keep shared role layouts, common controls and accessibility patterns consistent while role owners implement workflows (TR-04).
- **Current implementation/evidence and exact missing functionality:** Shared `DashboardLayout`, `Sidebar`, `Header`, `PageHeader`, `StatCard` and `BasicPage` exist. Static values, placeholder content, generic user initials, and limited loading/empty/error/form states mean they are not proof of working workflows.
- **Likely files:** `frontend/components/common/`, `frontend/components/navigation/`, `frontend/app/globals.css`, `frontend/constants/navigation.ts`.
- **Database impact:** None.
- **API/dependencies:** No new API; role contracts define the required controls.
- **Authorization/privacy and acceptance criteria:** UI visibility is not authorization. Do not render live-looking placeholders as real data; accessible labels and safe content rendering are required.
- **Acceptance / verification:** Shared components support keyboard use, responsive layouts, visible errors/loading/empty states, and no fabricated metrics; role developers retain ownership of domain forms/pages.
- **Required tests / definition of done:** Component/accessibility checks plus role-specific browser tests; no generic redesign outside assignment needs.
- **Estimated complexity / dependencies:** Medium; approved role contracts.

## TL-07 — Set cross-cutting performance and cache policy

- **Priority / baseline:** P1; NOT IMPLEMENTED.
- **Objective / requirements:** Define TR-05 performance behavior across public reference data and private customer/clinical data.
- **Current implementation/evidence and exact missing functionality:** No doctor APIs, TTL/invalidation or response Cache-Control/compression configuration is evidenced; one CRUD call uses `no-store`.
- **Likely files:** `next.config.ts`, shared BFF/API utilities, backend web configuration/controllers/services and role-specific write paths.
- **Database impact:** None expected; caching must not add persistence or change database semantics without a separate approved design.
- **API/dependencies:** TL-01 plus the public-data and write owners (MN-01/MN-02).
- **Authorization/privacy and acceptance criteria:** Public cache policy must never be reused for personal/clinical responses; private responses use no-store; invalidation follows committed writes.
- **Acceptance / verification:** Approved TTL, `Cache-Control`, compression and invalidation behavior are documented and measured against assignment targets without caching protected content.
- **Required tests / definition of done:** Cache expiry/invalidation, private header, compressed response and representative performance checks.
- **Estimated complexity / dependencies:** Medium; domain APIs and approved cache semantics.

## TL-08 — Coordinate integration, security and test evidence

- **Priority / baseline:** P0; PARTIALLY IMPLEMENTED only for current auth tests.
- **Objective / requirements:** Ensure assignment verification spans role workflows, BR boundaries, security, database and realtime requirements, including at least 30 documented test cases.
- **Current implementation/evidence and exact missing functionality:** Current test suites cover auth/security/config/CRUD BFF; no healthcare workflow or browser tests exist. CI builds/tests existing narrow coverage only.
- **Likely files:** `backend/src/test/`, `frontend/tests/`, role-owned tests and approved test-evidence location.
- **Database impact:** Test fixtures only, against an explicitly approved disposable database; no production/shared DB changes.
- **API/dependencies:** Role developers author behavior tests; Team Lead owns cross-role matrix, review and evidence completeness.
- **Authorization/privacy and acceptance criteria:** Synthetic data only; test denials at backend boundaries and ensure reports/logs contain no secrets or real medical data.
- **Acceptance / verification:** At least 30 distinct documented cases include setup/action/expected/actual/pass-fail and cover booking concurrency, ownership/roles, encryption, status/time rules, STOMP and frontend flows. Unrun cases remain NOT RUN/BLOCKED.
- **Required tests / definition of done:** Run approved focused checks and CI-equivalent commands; retain exact commands/output and failures; no blanket claim based on build/typecheck.
- **Estimated complexity / dependencies:** Large; all modules, approved disposable DB and test environments.

## TL-09 — Preserve delivery workflow and escalate maintainer decisions

- **Priority / baseline:** P1; NEEDS VERIFICATION for branch protection/remote policy; CI is protected.
- **Objective / requirements:** Keep current `dev` working practice and preserve existing CI/deployment while resolving the `dev`/`develop` trigger mismatch and other maintainer-only questions.
- **Current implementation/evidence and exact missing functionality:** CI triggers include `develop`/`main`, deployment is gated to successful pushes to `main`, and local documentation uses `dev`. Workflow deploys artifacts via existing SSH/systemd process; live production state was not verified.
- **Likely files:** Documentation and decision log only. `.github/workflows/**`, deployment scripts, AWS/Nginx/systemd and environment/secret configuration are read-only.
- **Database impact:** None; no database connection or migration is authorized.
- **API/dependencies:** Maintainer confirmation of branch/PR rules and production provider/routing; no deployment change authorized.
- **Authorization/privacy and acceptance criteria:** Do not access production, alter secrets/hosts, deploy, run migrations, or expose host details.
- **Acceptance / verification:** Maintainer decision is recorded; team follows existing approved PR flow; deployment remains untouched. CI branch mismatch is explicitly reported until resolved.
- **Required tests / definition of done:** Read-only workflow review and documented maintainer confirmation, not a workflow edit.
- **Estimated complexity / dependencies:** Medium; maintainer decision.

## TL-10 — Coordinate assignment evidence and release readiness

- **Priority / baseline:** P2; NOT IMPLEMENTED.
- **Objective / requirements:** Coordinate verified report, role manuals, contribution record, 30+ test evidence, synthetic demo and presentation requirements (DEL-01–DEL-05, PRES-01/02).
- **Current implementation/evidence and exact missing functionality:** Engineering docs are not the assignment report; live URLs, test accounts, report, final manual set, presentation and demo evidence are not established as complete.
- **Likely files:** Assignment deliverables and role manuals, with each developer supplying their own verified module evidence.
- **Database impact:** None; any database screenshots/evidence must use approved synthetic/disposable data.
- **API/dependencies:** Requires actual implementation/test evidence and course/team inputs; preserve the selected Section 15 deployment decision and both source documents.
- **Authorization/privacy and acceptance criteria:** No secrets/test credentials/real patient data in Git; disclose AI/external sources; do not manufacture contributions or claim unverified live behavior.
- **Acceptance / verification:** Submission checklist maps every claim to source/test/live evidence; role contributions are explainable; external forms/accounts are handled only through approved channels.
- **Required tests / definition of done:** Review all required report sections, word count, URLs only after authorized live verification, manual/demo evidence and group contribution requirements.
- **Estimated complexity / dependencies:** Medium; all roles, course/team and deployment authorization.
