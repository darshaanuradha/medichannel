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
| Implemented, proposal submitted for TL review | 3 (AD-01, AD-02, AD-03; AD-03 uncommitted) |
| In progress (partially implemented) | 2 (AD-05: account views and dashboard done, audit views not started; AD-06: role tests and a local end-to-end run done) |
| Not started | 1 (AD-04) |
| **Estimated completion** | **≈ 65–70 %** (3 full + most of AD-05's unblocked work + part of AD-06, out of 6 tasks of similar size) |

```
AD-01 ██████████  Proposal submitted (committed 038356e)
AD-02 █████████░  Proposal submitted (committed 5071f11); audit event deferred to AD-04
AD-03 █████████░  Proposal implemented (committed 51c03a3); browser-checked; migration renumbered V6 → V10; pending TL-01/02/03
AD-04 █░░░░░░░░░  Design proposal drafted (no code); blocked on TL-01/02/03 sign-off
AD-05 ███████░░░  In progress; account UI, dashboard, a11y and denial tests done and browser-checked; audit UI pending AD-04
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
**Status: Proposal Submitted (implemented, uncommitted, pending TL-01/02/03 review)**

Decisions taken by the ADMIN owner (2026-12-03), to be confirmed by the Team Lead:
- **Delivery:** the server generates the temporary password and returns it once to the ADMIN, who passes it on out of band. The ADMIN never sees the old password.
- **First login:** the staff member must replace the temporary password before any session is issued. The temporary password expires after 24 hours.

What was built:
- **Migration `V6__add_staff_password_reset_state.sql`** (forward-only; V1–V5 unchanged): adds `must_change_password` (default false) and `temporary_password_expires_at` to `users`. Applied successfully to the local database.
- **`POST /api/v1/admin/accounts/{id}/reset-password`** (ADMIN only, `StaffPasswordService`):
  - Only DOCTOR and MANAGER accounts can be reset. ADMIN, CUSTOMER and the caller's own account get a generic 409; an unknown id gets 404.
  - A 16-character password from `SecureRandom`, always containing a letter, a digit and a symbol. Only its BCrypt hash is stored.
  - Sets the change-required flag and the 24-hour expiry, and clears any login lockout.
  - The response (`userId`, `role`, `temporaryPassword`, `expiresAt`) is sent with `Cache-Control: no-store`. Its `toString()` redacts the password, so it is never logged.
- **Login change** (`AuthenticationService`, TL-owned): with a correct but still valid temporary password, login returns 403 `{"code":"PASSWORD_CHANGE_REQUIRED"}` and issues no token. An expired temporary password gets the normal generic 401. Wrong passwords still count toward the 5-attempt lockout.
- **`POST /api/v1/auth/first-login-password`** (unauthenticated, like login): takes email, temporary password and new password.
  - Uses the same lockout rules as login, plus a dummy hash check for unknown emails.
  - Rejects an expired temporary password, an inactive account, or an account with no pending change.
  - The new password must meet the existing policy and differ from the temporary one.
  - On success, clears the flag and expiry. The user then signs in normally.
- **Frontend:**
  - A "Reset password" button for DOCTOR and MANAGER rows on `/admin/users`, with a confirmation step. The temporary password appears once in a panel with Copy and "Done, hide it" buttons, and is kept only in memory.
  - The login page switches to a "Set a New Password" form when login reports a required change.
  - A new BFF route at `app/api/v1/auth/first-login-password` with CSRF checks, input limits and generic errors.
  - The admin BFF route and the `server-bff.ts` allow-list accept the new paths.
- **Tests:**
  - Backend: `StaffPasswordServiceTest` (new), `FirstLoginPasswordControllerTest` (new); reset cases added to `AdminAccountControllerSecurityTest` and to the role matrix in `AdminAuthorizationMatrixTest`; temporary-password login cases added to `AuthenticationServiceTest`. 361 of 362 pass. The one failure is `BackendApplicationTests.contextLoads`, which needs a database URL in the shell and is unrelated to AD-03.
  - Frontend: `tests/first-login-password-route.test.ts` (new) and reset cases in `admin-accounts-route.test.ts`. Vitest passes 119 of 119; lint and `tsc` are clean.
- **Open points for the Team Lead:**
  - Sessions the staff member already had stay valid after a reset until they expire. There is no per-user token revocation (same TL-02 gap as deactivation).
  - The lockout limits (5 attempts, 15 minutes) are copied from `AuthenticationService`, so a future change has to be made in both places.
  - No audit event is written for a reset yet (AD-04).
- **Manual browser check (2026-12-03/04): passed, all 11 steps.** Run against the local frontend (`localhost:3000`) and backend (`localhost:8080`, V6 applied):

  | Step | Expected | Actual |
  |---|---|---|
  | ADMIN creates a test DOCTOR on `/admin/users` | Created, row appears | ✅ |
  | ADMIN clicks Reset password and confirms | Panel shows 16-character temporary password, expiry about 24 h ahead, Copy and "Done, hide it" | ✅ |
  | "Done, hide it", then page refresh | Panel gone, not shown again | ✅ |
  | Reset button on ADMIN and CUSTOMER rows | Not shown | ✅ |
  | DOCTOR signs in with the old password | "Invalid email or password" | ✅ |
  | DOCTOR signs in with the temporary password | "Set a New Password" form, no dashboard | ✅ |
  | Weak new password (`abc`) | Password-rule error | ✅ |
  | New password equal to the temporary one | Reuse error | ✅ |
  | Valid new password | Success notice, back to sign-in | ✅ |
  | DOCTOR signs in with the new password | Doctor dashboard | ✅ |
  | DOCTOR signs in with the temporary password again | "Invalid email or password" | ✅ |

### AD-04: Administrative audit and system overview
**Status: Design proposal drafted (2026-12-04), no code.** Blocked on:
- TL-01: event fields, filters and retention.
- TL-02: allowed non-clinical metadata.
- TL-03: migration review for the `audit_logs` table.

#### Current state
- `audit_logs` (V2) has `id`, `user_id` (actor), `action`, `entity_type`, `entity_id`, `ip_address`, `created_at`, with indexes on `(user_id, created_at DESC)` and `(entity_type, entity_id)`.
- Commit `1271476` added `AuditLog`, `AuditLogRepository` and `StaffAccountCreationAuditWriter`, used by the new `/api/v1/admin/staff-accounts` API. It writes `STAFF_ACCOUNT_CREATED`, `STAFF_ACCOUNT_ACTIVATED` and `STAFF_ACTIVATION_CODE_REISSUED`.
- The ADMIN `/api/v1/admin/accounts` API (AD-01–03) writes no audit events yet.
- **Overlap for the TL:** two admin account APIs now exist (`/admin/accounts` from AD-01–03 and `/admin/staff-accounts` from `1271476`). Which one stays decides where AD-04 events are written.

#### Proposed events (for TL-01/02 approval)
Only actor id, action, target type and target id, time, and optionally IP. Never emails, names, passwords, temporary passwords, tokens, hashes, ciphertext or any clinical content.

| Action | Written by | Target |
|---|---|---|
| `STAFF_ACCOUNT_CREATED` | AD-01 create (already written by `/staff-accounts`) | `USER` / id |
| `ACCOUNT_ACTIVATED`, `ACCOUNT_DEACTIVATED` | AD-02 | `USER` / id |
| `STAFF_PASSWORD_RESET` | AD-03 reset | `USER` / id |
| `FIRST_LOGIN_PASSWORD_CHANGED` | AD-03 first-login change | `USER` / id (actor = the user) |
| `LOGIN_LOCKED` | login lockout (TL-02 owned) | `USER` / id |
| Clinical-module events (e.g. note revised) | module owners, if TL-02 allows | id only, no payload |

#### Proposed read API (ADMIN only, read-only)
- `GET /api/v1/admin/audit-events?page=&size=&action=&actorId=&targetType=&targetId=&from=&to=`, size 1–100, newest first, `Cache-Control: no-store`.
- Response items: `id`, `occurredAt`, `actorId`, `action`, `targetType`, `targetId`. IP left out unless TL-02 allows it.
- No create, update or delete endpoints. Unknown `action`/`targetType` values are rejected with 400.

#### Immutability and retention (proposed, needs TL-03 migration review)
- A forward migration adding a trigger that rejects `UPDATE` and `DELETE` on `audit_logs`, except through an approved retention job.
- Retention period to be set by TL-01 (proposal: 1 year), purged by a scheduled job that is itself audited.
- `user_id` stays `ON DELETE SET NULL` (existing V2 rule).

#### System overview (AD-04 part 2)
- Dashboard cards already show account counts (AD-05). Proposed additions: audit events in the last 24 hours, recent lockouts, recent resets; counts only.

#### Tests planned
Event written for each action above; no sensitive field in stored rows or responses; filtering and paging; role denial for anonymous, CUSTOMER, DOCTOR and MANAGER; update and delete refused; retention purge.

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
- **Done: manual browser check (2026-12-04), all 20 steps passed.**

  | Area | Checks | Result |
  |---|---|---|
  | `/admin/dashboard` | Five count cards load; counts match `/admin/users` filters; no Appointments card or made-up figures | ✅ |
  | Create form | Required-field error; weak password rejected and field cleared; generic duplicate error; valid DOCTOR created | ✅ |
  | Account list | Role/status filters reset to page 1; Refresh loading state; Deactivate confirms (cancel does nothing); Activate; only id, role, status shown; paging | ✅ |
  | Keyboard and accessibility | Visible focus outline on all buttons; errors linked to fields | ✅ |
  | Phone width (~375px) | Two-column filters, full-width Refresh; table scrolls sideways; tap targets; cards stack | ✅ |
  | Direct access | Signed-out visitor sent to `/login`; DOCTOR sent to own dashboard | ✅ |

- **Remaining:**
  - Audit and system overview views (need AD-04).
  - Automated browser end-to-end tests (no browser test tool in the project yet; a team decision).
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
- **Done: error and log redaction review (2026-12-04, code review, no code changed).**

  | Check | Result |
  |---|---|
  | Backend log statements (`log.*`, `System.out`, `printStackTrace`) | ✅ None in the backend, so no email, password, token or clinical data is logged. No SQL or debug logging is configured. |
  | `AdminAccountController` errors | ✅ Every exception maps to a fixed message ("Invalid account request", "Account could not be created", "Account not found", "Account status could not be changed", "Password could not be reset for this account", "Account request failed"). Database and unexpected errors are caught by its own `RuntimeException` handler, so no exception text is returned. |
  | `FirstLoginPasswordController` and login errors | ✅ Fixed messages only; wrong email, wrong or expired temporary password, inactive account and no pending change all return the same "Invalid email or password". |
  | Admin, first-login and login BFF routes | ✅ Backend error bodies are replaced with generic messages; network and configuration errors return fixed text (covered by the Vitest "private backend detail" tests). |
  | Secret-carrying ADMIN DTOs | ✅ `AdminCreateAccountRequest`, `FirstLoginPasswordChangeRequest` and `AdminPasswordResetResponse` override `toString()` to redact passwords. |
  | Account responses | ✅ Only `userId`, `role`, `active` (and the one-time temporary password with `no-store`). |

  **Findings for the Team Lead (not ADMIN-owned, not changed):**
  - `GlobalExceptionHandler` (shared) maps any `RuntimeException` to **404 with the raw `exception.getMessage()`**. Admin controllers are not affected because their own handlers run first, but any controller without a local handler can return internal messages to clients. Suggest a generic 500 message.
  - A validation failure on `POST /admin/accounts` (`MethodArgumentNotValidException`) falls through to `GlobalExceptionHandler`, which returns the field's static validation text (for example "Password is required"). This contains no user data, but it is inconsistent with the other generic admin messages; the admin controller could add a local handler once the TL agrees.
  - `LoginRequest`, `RegistrationRequest`, `ActivateStaffRequest` and `CreatedStaffAccountResponse` / `ReissuedStaffActivationCodeResponse` (from `1271476`) hold passwords or activation codes but keep the default record `toString()`, which would print them if ever logged. Suggest redacted `toString()` as in the ADMIN DTOs.
  - The `DataAccessException` handler comment says "details stay in the server log", but nothing logs them. Operational logging (without personal data) is a TL-02 decision.
- **Remaining:**
  - STOMP destination checks (no WebSocket config exists yet).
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

### AD-03 (uncommitted)
| File | Type | Owner |
|---|---|---|
| `backend/.../db/migration/V6__add_staff_password_reset_state.sql` | New | ADMIN, **TL-03 review** |
| `backend/.../service/StaffPasswordService.java` | New | ADMIN |
| `backend/.../controller/FirstLoginPasswordController.java` | New | ADMIN |
| `backend/.../dto/AdminPasswordResetResponse.java` | New | ADMIN |
| `backend/.../dto/FirstLoginPasswordChangeRequest.java` | New | ADMIN |
| `backend/.../controller/AdminAccountController.java` | Modified (reset endpoint) | ADMIN |
| `backend/.../entity/User.java` | Modified (two fields) | **Shared, needs review** |
| `backend/.../service/AuthenticationService.java` | Modified (change-required check) | **TL-02, needs review** |
| `backend/.../controller/AuthenticationController.java` | Modified (403 handler) | **TL-02, needs review** |
| `backend/.../service/UserCreationService.java` | Modified (password check made public) | **Shared, needs review** |
| `backend/.../config/SecurityConfig.java` | Modified (two rules) | **TL-02, needs review** |
| `backend/src/test/...` | 2 new test classes, 3 extended | ADMIN |
| `frontend/app/api/v1/auth/first-login-password/route.ts` | New | ADMIN, **TL-04 review** |
| `frontend/app/(auth)/login/FirstLoginPasswordForm.tsx` | New | ADMIN |
| `frontend/app/(auth)/login/page.tsx` | Modified | **Shared auth UI, needs review** |
| `frontend/app/api/v1/auth/login/route.ts` | Modified (403 mapping) | **TL-04, needs review** |
| `frontend/lib/auth-client.ts`, `frontend/lib/auth-contract.ts` | Modified | **Shared, needs review** |
| `frontend/lib/server-bff.ts` | Modified (allow-list) | **TL-04, needs review** |
| `frontend/app/(admin)/admin/users/AccountManager.tsx`, `accounts.module.css` | Modified (reset UI) | ADMIN |
| `frontend/app/api/v1/admin/accounts/[[...path]]/route.ts` | Modified (reset path) | ADMIN |
| `frontend/tests/first-login-password-route.test.ts` | New | ADMIN |
| `frontend/tests/admin-accounts-route.test.ts` | Modified | ADMIN |

---

## 4. Team Lead permissions needed

**Updated:** 2026-12-10. Items 1–3 block the merge into `dev`, so they come first.

### Blocking
| # | Item | Who | Permission needed |
|---|---|---|---|
| 1 | Migration numbers | TL-03 | Decide who renumbers the two `V6` files on this branch, and the `V7` files that will clash after merging `dev`. Approve the ADMIN migrations `V10` (password reset) and `V11` (audit log protection). |
| 2 | Java version | All TLs | Choose 21 (this branch) or 25 (`dev`). |
| 3 | Duplicate account APIs | TL-01 | Keep `/api/v1/admin/accounts` (AD-01–03), `/api/v1/admin/staff-accounts` (`1271476`), or both. |

### Approval of completed work
| # | Item | Who | Permission needed |
|---|---|---|---|
| 4 | Admin APIs | TL-01 | Approve the account, password reset, audit and overview endpoints, and the rule that an ADMIN cannot deactivate their own account or the last active ADMIN. |
| 5 | Password reset rules | TL-01/02, maintainer | Approve: the ADMIN sees the temporary password once and passes it on; it expires after 24 hours and must be changed at first login (login returns 403 `PASSWORD_CHANGE_REQUIRED`). |
| 6 | Audit contents | TL-01/02 | Approve the recorded events and fields (no personal or clinical data), and set the retention period (proposal: 1 year). |
| 7 | Backend shared files edited | TL-02, file owners | Review `SecurityConfig`, `AuthenticationService`, `AuthenticationController`, `User`, `UserRepository`, `UserCreationService` and `AuditLog`. |
| 8 | Frontend shared files edited | TL-04, file owners | Review `server-bff.ts`, `auth-client.ts`, `auth-contract.ts`, the login page and the login BFF route. |

### Decisions on open issues
| # | Item | Who | Permission needed |
|---|---|---|---|
| 9 | A 403 turns into 401 in the running server | TL-02 | Permit `/error` in `SecurityConfig`, so refused users get 403 and are not logged out by the frontend. |
| 10 | Existing sessions | TL-02 | Decide whether deactivating an account or resetting its password ends its sessions immediately. |
| 11 | Email search | TL-01/02 | Emails are encrypted: decide whether the account list supports exact-email search or none. |

---

## 5. Suggested next steps
0. **Migration clash (found 2026-12-04):** commit `1271476` added `V6__staff_provisioning_expand.sql` and `V6__add_one_active_booking_per_patient_session.sql`, alongside AD-03's V6. Flyway refuses duplicate versions. AD-03's file was renamed to `V10__add_staff_password_reset_state.sql`. The two other V6 files are not ADMIN-owned and still clash with each other; the TL-03 owner must renumber one.
1. AD-03 browser check passed; commit AD-03 together with the uncommitted AD-05 work (dashboard, accessibility, denial tests).
2. Merge the latest `dev` and resolve any conflicts in `SecurityConfig` and `UserRepository`.
3. Open a PR into `dev` that flags the TL-02 and TL-04 file edits, the open TL-01 questions, the 403→401 finding, and the `pom.xml` change below.
4. Update the AD-06 clinical-path list when the clinical modules publish their endpoints.

> **Note:** commit `4a66817` also lowered `java.version` in `backend/pom.xml` from 25 to 21 to match the locally installed JDK. This affects the whole project and needs team agreement before it is merged.
