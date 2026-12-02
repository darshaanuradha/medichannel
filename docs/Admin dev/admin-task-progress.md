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
| In progress (partially implemented) | 1 (AD-05: account views done, audit views not started) |
| Not started | 3 (AD-03, AD-04, AD-06) |
| **Estimated completion** | **≈ 40 %** (2 full + about half of AD-05, out of 6 tasks of similar size) |

```
AD-01 ██████████  Proposal submitted (committed 038356e)
AD-02 █████████░  Proposal submitted (committed 5071f11); audit event deferred to AD-04
AD-03 ░░░░░░░░░░  Not started; blocked on TL-01/02 + delivery-channel decision
AD-04 ░░░░░░░░░░  Not started; blocked on TL-01/02/03
AD-05 █████░░░░░  In progress; account UI done (uncommitted), audit UI pending AD-04
AD-06 ░░░░░░░░░░  Not started; depends on AD-01–05 and TL-08/TL-10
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
**Status: In Progress (account management done, uncommitted; audit views not started)**

- **Done:** the `/admin/users` page.
  - A create-staff form. The password field is cleared after every attempt.
  - Role and status filters, paging, and a confirmation step before deactivation.
  - Loading, empty and error states. Only id, role and status are shown.
- **Done:** a dedicated BFF route at `app/api/v1/admin/accounts/[[...path]]`.
  - Strict query and path validation, CSRF and session checks, and a JSON body limit of 4 KB.
  - Backend errors are mapped to generic messages, and responses use `no-store`.
- **Done:** 35 Vitest route tests. Vitest passes 97/97 and lint is clean.
- **Remaining:**
  - Audit and system overview views (need AD-04).
  - Browser end-to-end flows, plus responsive and accessibility checks.
  - Replacing the dashboard, doctors and reports placeholders.

### AD-06: Verify ADMIN authorization, privacy and document workflows
**Status: Not Started.**
- Depends on AD-01–05, the TL-08 test matrix and the TL-10 report format.
- Partial evidence already exists: the role-denial security tests from AD-01 and AD-02.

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
| `repository/UserRepository.java` | Modified (+15) | **Shared, needs review** |
| `config/SecurityConfig.java` | Modified (+9) | **TL-02, needs review** |

### Frontend (uncommitted)
| File | Type | Owner |
|---|---|---|
| `app/(admin)/admin/users/page.tsx` | Modified | ADMIN |
| `app/(admin)/admin/users/AccountManager.tsx` | New | ADMIN |
| `app/(admin)/admin/users/accounts.module.css` | New | ADMIN |
| `app/api/v1/admin/accounts/[[...path]]/route.ts` | New | ADMIN |
| `tests/admin-accounts-route.test.ts` | New | ADMIN |
| `lib/server-bff.ts` | Modified (allow-list for admin paths) | **TL-04, needs review** |

---

## 4. Pending Team Lead dependencies

| Item | TL task | What is needed |
|---|---|---|
| Account API contract (fields, statuses, paging, endpoint names) | TL-01 | Approve or adjust the proposed `/api/v1/admin/accounts` endpoints |
| `SecurityConfig.java` ADMIN rules | TL-02 | Review the edit outside ADMIN ownership (high merge-conflict risk) |
| JWT remains valid after deactivation until it expires | TL-02 | Decide on token revocation or an active-account check |
| `UserRepository.java` finders | Shared/TL | Review the added query methods (medium merge-conflict risk) |
| `server-bff.ts` allow-list and query support | TL-04 | Review the edit outside ADMIN ownership |
| Self and last-ADMIN safeguards | TL-01 | Confirm these rules match the intended policy |
| Email search on the account list | TL-01/02 | Decide; emails are encrypted, so the list has no email search |
| Audit trail for account actions | TL-01/02/03 | Needed for AD-02 completeness and AD-04 |
| Reset and first-login semantics | TL-01/02/03 + maintainer | Unblocks AD-03 |

---

## 5. Suggested next steps
1. Commit the AD-05 frontend work.
2. Merge the latest `dev` and resolve any conflicts in `SecurityConfig` and `UserRepository`.
3. Open a PR into `dev` that flags the TL-02 and TL-04 file edits and the open TL-01 questions.
4. While TL decisions are pending, start AD-06 role-matrix tests for the endpoints that already exist.
