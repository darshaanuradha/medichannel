# ADMIN Module — Task Progress Report

**Owner:** Developer 4 (ADMIN)
**Branch:** `feature/Admin_dev_shakila` (base: `dev`)
**Contract:** [admin-task-contracts.md](../team-tasks/admin-task-contracts.md)
**Report date:** 2026-12-03

> All implemented API endpoints are **proposals**. They are flagged "pending TL-01 approval", because TL-01 has not yet signed off the account API contract.

---

## 1. Overall summary

| Metric | Value |
|---|---|
| Tasks in contract | 6 (AD-01 … AD-06) |
| Implemented, proposal submitted for TL review | 2 (AD-01, AD-02) |
| In progress (partially implemented) | 2 (AD-05: account views and dashboard done, audit views not started; AD-06: role tests and a local end-to-end run done) |
| Not started | 2 (AD-03, AD-04) |
| **Estimated completion** | **≈ 50–55 %** (2 full + most of AD-05's unblocked work + part of AD-06, out of 6 tasks of similar size) |

```
AD-01 ██████████  Proposal submitted (committed 038356e)
AD-02 █████████░  Proposal submitted (committed 5071f11); audit event deferred to AD-04
AD-03 ░░░░░░░░░░  Not started; blocked on TL-01/02 + delivery-channel decision
AD-04 ░░░░░░░░░░  Not started; blocked on TL-01/02/03
AD-05 ██████░░░░  In progress; account UI (794f365) + dashboard, a11y and denial tests (uncommitted); audit UI pending AD-04
AD-06 ████░░░░░░  In progress; role-matrix tests (4a66817) + local end-to-end run; rest depends on AD-03–05 and TL-08/TL-10
```

---

## 2. Breakdown by task

### AD-01: Provision DOCTOR and MANAGER accounts
**Status: Proposal Submitted (implemented, committed `038356e`, pending TL review)**

- `POST /api/v1/admin/accounts` (ADMIN only). The role is restricted to DOCTOR or MANAGER on the server, so CUSTOMER or ADMIN cannot be created and a role cannot be escalated.
- The ADMIN enters the initial password, which is BCrypt-hashed. The password is never logged and never returned. The response contains only `userId`, `role` and `active`.
- A duplicate identity is rejected with a generic 409.
- Tests cover denial for anonymous, CUSTOMER, MANAGER and DOCTOR users, valid creation, rejected escalation, duplicates, hashing and no plaintext in logs.
- Public registration still creates CUSTOMER only and was not changed.

### AD-02: Account activation and lifecycle
**Status: Proposal Submitted (implemented, committed `5071f11`, pending TL review)**

- `GET /api/v1/admin/accounts?page=&size=&role=&active=` returns a paged list (size 1–100).
- `POST /api/v1/admin/accounts/{id}/activate` and `POST /api/v1/admin/accounts/{id}/deactivate`.
- Safeguards:
  - An ADMIN cannot deactivate their own account.
  - The last active ADMIN cannot be deactivated. A Postgres advisory lock serializes concurrent changes.
- The DTOs expose only `userId`, `role` and `active`. They contain no email, hash, JWT, HMAC or ciphertext.
- **Gaps against the contract:**
  - No audit event is written yet (deferred to AD-04).
  - There is no email search, because emails are stored encrypted. This needs a TL-01 decision.

### AD-03: Staff password reset and first-login handling
**Status: Not Started.** Blocked on:
- TL-01/02: the reset credential lifecycle and first-login semantics.
- TL-03: a possible new field and migration.
- A maintainer decision on the out-of-band delivery channel.

### AD-04: Administrative audit and system overview
**Status: Not Started.** Blocked on:
- TL-01: event fields, filters and retention.
- TL-02: allowed non-clinical metadata.
- TL-03: migration review for the `audit_logs` table.

### AD-05: ADMIN frontend and role-safe management views
**Status: In Progress (account management committed `794f365`; dashboard, accessibility and denial tests uncommitted; audit views not started)**

- **Done:** the `/admin/users` page.
  - A create-staff form. The password field is cleared after every attempt.
  - Role and status filters, paging, and a confirmation step before deactivation.
  - Loading, empty and error states. Only id, role and status are shown.
- **Done:** a dedicated BFF route at `app/api/v1/admin/accounts/[[...path]]`.
  - Strict query and path validation, CSRF and session checks, and a JSON body limit of 4 KB.
  - Backend errors are mapped to generic messages, and responses use `no-store`.
- **Done:** 35 Vitest route tests.
- **Done (uncommitted):** the `/admin/dashboard` page shows real account counts.
  - The made-up figures were removed. The cards show total accounts, doctors, managers, patients and inactive accounts, counted through the existing list endpoint (`size=1`, `totalElements` only). No new backend endpoint was needed.
  - The "Appointments" card was removed, because appointments are not ADMIN data.
- **Done (uncommitted):** accessibility and phone-width fixes on `/admin/users`.
  - Form errors are linked to the email and password fields.
  - The list is marked busy while loading, the table has a screen-reader caption, and the page number is announced.
  - Row buttons have a visible keyboard focus outline and a larger tap target. Below 600px the filters use a two-column grid.
- **Done (uncommitted):** `tests/admin-access-denial.test.ts` (9 tests).
  - The proxy returns a generic "Access denied" 403 for list, create, activate and deactivate when the backend refuses, without passing on backend error text or clearing the session.
  - The `/admin` page guard sends a visitor without a session to `/login`, and CUSTOMER, DOCTOR and MANAGER users to their own dashboards. Only ADMIN gets through.
- Vitest passes 106/106. Lint and `tsc` are clean.
- **Remaining:**
  - Audit and system overview views (need AD-04).
  - Automated browser end-to-end tests (no browser test tool in the project yet; a team decision).
  - A manual browser check of the dashboard and the phone layout.
  - The doctors page is MANAGER-owned and the reports page needs AD-04, so both placeholders are left alone.

### AD-06: Verify ADMIN authorization, privacy and document workflows
**Status: In Progress (role-matrix tests committed `4a66817`)**
- **Done:** `AdminAuthorizationMatrixTest` (119 tests, all passing; no production code changed).
  - Every `/api/v1/admin/accounts` operation (list, create, activate, deactivate) against anonymous, CUSTOMER, DOCTOR, MANAGER and ADMIN: 401 / 403 / 403 / 403 / success. The service is never called for refused callers.
  - Methods and paths outside the approved API (PUT, PATCH, DELETE, `GET /{id}`, `/{id}/role`, `/{id}/password`, extra segments, other `/api/v1/admin/*` paths) are refused for every caller.
  - ADMIN is refused (403) on clinical paths: appointments and visit reasons, consultations and clinical notes, prescriptions, chat, customer profile and dashboard, notifications, `/ws`, and clinical-looking paths under `/admin/accounts/{id}/…`.
- **Caveat:** no clinical controllers exist yet, so the clinical cases currently prove only that the deny-by-default rule refuses ADMIN. They act as a regression guard. The paths are provisional and must be updated when those modules publish their real endpoints.
- **Done:** frontend direct-route denial tests (see AD-05).
- **Done: local end-to-end run (2026-12-03).** Ran against a fresh `medichannel_dev` database on PostgreSQL 18 with Java 21. All 5 Flyway migrations applied and the bootstrap ADMIN was created. Results:

  | Check | Expected | Actual |
  |---|---|---|
  | ADMIN login (backend and through the frontend proxy) | 200 | ✅ 200 |
  | Create DOCTOR | 201, only `userId`/`role`/`active` | ✅ 201 |
  | Create ADMIN | 400 | ✅ 400 |
  | Duplicate email | 409, generic | ✅ 409 |
  | List accounts | 200, no email or hash | ✅ 200 |
  | Deactivate, then reactivate, the DOCTOR | 200 | ✅ 200 / 200 |
  | ADMIN deactivates own account | 409 | ✅ 409 |
  | `/admin/dashboard` and `/admin/users` with an ADMIN session | page loads | ✅ loads |
  | `/admin/dashboard` without a session | redirect to `/login` | ✅ redirect |
  | DOCTOR calls `GET /api/v1/admin/accounts` | 403 | ⚠️ **401** (refused) |
  | ADMIN calls `GET /api/v1/prescriptions` | 403 | ⚠️ **401** (refused) |

- **Finding (shared security code, TL-02):** in the running server a 403 becomes 401. Spring Security refuses with 403, the server re-dispatches to `/error`, and that second pass has no authentication, so `/error` is refused as anonymous. The `@WebMvcTest` tests do not take this path, which is why they see 403. Access stays denied, but the admin proxy treats 401 as an expired session and clears the login cookie, so a non-ADMIN user who hits an admin URL is logged out instead of seeing "Access denied". The likely fix is to permit `/error` in `SecurityConfig`. ADMIN code was not changed.
- **Remaining:**
  - STOMP destination checks (no WebSocket config exists yet).
  - Log and error redaction checks across all admin operations.
  - Evidence write-up in the TL-10 report format.
- Depends on AD-03–05, the TL-08 test matrix and the TL-10 report format.

---

## 3. Files created or modified

### Backend (committed in `038356e` and `5071f11`; 10 files, +1050 lines against `dev`)
| File | Type | Owner |
|---|---|---|
| `controller/AdminAccountController.java` | New | ADMIN |
| `service/AdminAccountService.java` | New | ADMIN |
| `dto/AdminCreateAccountRequest.java` | New | ADMIN |
| `dto/AdminAccountResponse.java` | New | ADMIN |
| `dto/AdminAccountPageResponse.java` | New | ADMIN |
| `test/.../AdminAccountControllerSecurityTest.java` | New | ADMIN |
| `test/.../AdminAccountServiceTest.java` | New | ADMIN |
| `test/.../AdminAccountLifecycleServiceTest.java` | New | ADMIN |
| `test/.../AdminAuthorizationMatrixTest.java` (`4a66817`) | New | ADMIN |
| `repository/UserRepository.java` | Modified (+15) | **Shared, needs review** |
| `config/SecurityConfig.java` | Modified (+9) | **TL-02, needs review** |

### Frontend (committed in `794f365`)
| File | Type | Owner |
|---|---|---|
| `app/(admin)/admin/users/page.tsx` | Modified | ADMIN |
| `app/(admin)/admin/users/AccountManager.tsx` | New | ADMIN |
| `app/(admin)/admin/users/accounts.module.css` | New | ADMIN |
| `app/api/v1/admin/accounts/[[...path]]/route.ts` | New | ADMIN |
| `tests/admin-accounts-route.test.ts` | New | ADMIN |
| `lib/server-bff.ts` | Modified (allow-list for admin paths) | **TL-04, needs review** |

### Frontend (uncommitted)
| File | Type | Owner |
|---|---|---|
| `app/(admin)/admin/dashboard/page.tsx` | Modified | ADMIN |
| `app/(admin)/admin/dashboard/AccountOverview.tsx` | New | ADMIN |
| `app/(admin)/admin/users/AccountManager.tsx` | Modified (accessibility) | ADMIN |
| `app/(admin)/admin/users/accounts.module.css` | Modified (focus and phone layout) | ADMIN |
| `tests/admin-access-denial.test.ts` | New | ADMIN |

---

## 4. Pending Team Lead dependencies

| Item | TL task | What is needed |
|---|---|---|
| Account API contract (fields, statuses, paging, endpoint names) | TL-01 | Approve or adjust the proposed `/api/v1/admin/accounts` endpoints |
| `SecurityConfig.java` ADMIN rules | TL-02 | Review the edit outside ADMIN ownership (high merge-conflict risk) |
| JWT remains valid after deactivation until it expires | TL-02 | Decide on token revocation or an active-account check |
| A 403 turns into 401 in the running server (`/error` re-dispatch) | TL-02 | Permit `/error` so refused users get 403 and are not logged out by the frontend |
| `UserRepository.java` finders | Shared/TL | Review the added query methods (medium merge-conflict risk) |
| `server-bff.ts` allow-list and query support | TL-04 | Review the edit outside ADMIN ownership |
| Self and last-ADMIN safeguards | TL-01 | Confirm these rules match the intended policy |
| Email search on the account list | TL-01/02 | Decide; emails are encrypted, so the list has no email search |
| Audit trail for account actions | TL-01/02/03 | Needed for AD-02 completeness and AD-04 |
| Reset and first-login semantics | TL-01/02/03 + maintainer | Unblocks AD-03 |

---

## 5. Suggested next steps
1. Commit the uncommitted AD-05 work (dashboard, accessibility, denial tests) after a manual browser check.
2. Merge the latest `dev` and resolve any conflicts in `SecurityConfig` and `UserRepository`.
3. Open a PR into `dev` that flags the TL-02 and TL-04 file edits, the open TL-01 questions, the 403→401 finding, and the `pom.xml` change below.
4. Update the AD-06 clinical-path list when the clinical modules publish their endpoints.

> **Note:** commit `4a66817` also lowered `java.version` in `backend/pom.xml` from 25 to 21 to match the locally installed JDK. This affects the whole project and needs team agreement before it is merged.
