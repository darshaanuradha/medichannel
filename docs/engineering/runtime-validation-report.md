# Stage 2D.1 PostgreSQL Runtime Verification Report

**Generated:** 2026-11-30
**Target:** MediChannel backend staff activation and V6 migration
**Status:** PASS — authorized disposable PostgreSQL test scope only

## Summary

| Step | Status | Exit code | Result |
|---|---|---:|---|
| Test compilation | PASS | 0 | `.\mvnw.cmd clean test-compile` |
| V1–V6 migration/backfill | PASS | 0 | 1 migration test; Flyway applied V1–V5, synthetic legacy rows, then V6 |
| PostgreSQL activation integration | PASS | 0 | 8 tests; 0 failures, 0 errors, 0 skipped |
| Focused regression | PASS | 0 | 176 tests; 0 failures, 0 errors, 0 skipped |
| Disposable-cluster cleanup | PASS | 0 | No remaining test connections; server stopped; unique data directory removed |
| `git diff --check` | PASS | 0 | No whitespace errors |

The test batches executed **185 test cases total** (1 + 8 + 176), with no failures, errors, or skips. The shell runner exited 0. No application deployment or standalone production-like server was started; Spring's application context was loaded inside the PostgreSQL integration tests. No browser or WebSocket flow was in scope.

## Disposable PostgreSQL isolation

Before any migration or test, the runner positively verified:

- Host: `127.0.0.1`
- Port: `56438` (dynamically selected for this run)
- Database: `medichannel_stage2d_727a9b4ba891`
- Server: PostgreSQL 18
- Data directory: a newly initialized, unique GUID-named directory under the user's temporary directory
- Public tables before migration: `0`
- Isolation: `initdb` created a fresh cluster; the runner and Java preflights matched the database URL, host, port, database name, and cluster data directory.

The run did not connect to `medichannel_dev`, any other existing development database, a shared database, or production. It used the PostgreSQL utilities already installed in the Windows environment; no Docker container or H2 substitute was used. No password, activation code, or cryptographic-key value is included in this report.

## V6 migration and compatibility

`StaffActivationPostgresMigrationTest.flywayBackfillsLegacyRowsBeforeApplyingV6`:

1. Confirmed the dedicated database was empty.
2. Applied V1–V5 and verified five successful Flyway history rows.
3. Inserted synthetic legacy users.
4. Applied V6, ran Flyway validation, and verified six successful history rows.
5. Verified legacy active/inactive backfill to `ACTIVE`/`DEACTIVATED`, synchronized `active` values, and preservation of legacy user fields.

The PostgreSQL compatibility SQL then exercised legacy and new `account_status`/`active` synchronization, pending-account behavior, inconsistent-field rejection, activation-code target/issuer foreign keys, check constraints, outstanding-code uniqueness, retained consumed/revoked records, and required activation/rate-limit indexes and unique constraints. It completed with `ON_ERROR_STOP=1`.

The application integration test also started against the migrated PostgreSQL schema with JPA validation enabled. These results verify V6 only in the disposable test cluster; no existing database was migrated or verified.

## Activation, concurrency, rollback, and regression

### Successful activation

`successfulActivationPersistsOnlyCommittedStateAndActivatesLogin` verified that a pending DOCTOR became `ACTIVE`, the password hash changed and matched the submitted password, the activation code was consumed, and exactly one `STAFF_ACCOUNT_ACTIVATED` audit row existed. It also checked that no plaintext email, display name, or activation code was persisted, and that the response did not issue a JWT, session, or cookie. Authentication after activation succeeded.

### Concurrent activation

`concurrentActivationAllowsOnlyOneSuccessAndOneAudit` used two separate HTTP requests and independent database connections. The test held the target user row lock and waited until PostgreSQL reported both request backends blocked on that row before releasing the lock. Assertions verified exactly one HTTP 204 and one generic HTTP 400, one activated account, one consumed activation code, and one activation audit record.

### Transaction rollback injection

Each failure trigger exists only in the integration test database and is removed during test cleanup. The following cases each passed and verified a full rollback to pending status, the original placeholder password hash, an unconsumed/unrevoked activation code, and no activation audit:

- `passwordUpdateFailureRollsBackTheCompleteActivation`
- `statusAndCodeConsumptionFailureRollsBackTheCompleteActivation`
- `auditInsertionFailureRollsBackTheCompleteActivation`

### Regression

The eight integration cases include CUSTOMER authentication, pending staff login rejection, and active staff authentication after activation. The 176-test focused regression batch includes authentication, authorization (including ADMIN/MANAGER restrictions), provisioning, activation crypto, email crypto, and JWT behavior. The full related test selection passed; this does not establish unimplemented healthcare, ownership/privacy, browser, or WebSocket behavior.

## Exact commands and results

```powershell
Set-Location backend
.\mvnw.cmd clean test-compile
```

Result: exit code `0`.

```powershell
& '.\backend\scripts\test-stage2d-postgres.ps1'
```

Result: exit code `0`. The runner invokes three Maven test batches:

1. `-Dtest=StaffActivationPostgresMigrationTest` — 1 passed.
2. `-Dtest=StaffActivationPostgresIntegrationTest` — 8 passed.
3. Focused authentication/authorization/provisioning/cryptography/JWT regression selection — 176 passed.

Each batch reported 0 failures, 0 errors, and 0 skipped. PowerShell parser validation passed. `git diff --check` passed.

## Cleanup and limits

Before shutdown, the runner queried `pg_stat_activity` and verified zero remaining test connections. It stopped the disposable PostgreSQL server and removed only the unique directory it had created. A follow-up check found no PostgreSQL process referencing that cluster directory and no matching temporary directory.

No production source, migration, existing database, CI/CD workflow, deployment script, hosting configuration, or infrastructure was modified. No commit or push was made. Results do not verify V6 on `medichannel_dev` or another environment, live deployment, frontend browser behavior, WebSocket behavior, or the assignment's complete 30-case evidence matrix.
