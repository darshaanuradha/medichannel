# Stage 2E PostgreSQL Rate-Limit Verification Report

**Date:** 1 December 2026  
**Status:** Implemented and verified on a fresh disposable PostgreSQL cluster; not deployed.  
**Scope:** Staff activation, ADMIN staff creation, activation-code reissue, PostgreSQL-backed counters, and bounded cleanup. No migration or deployment changes.

## Initial inspection and design

- V6 already defines `public.staff_activation_rate_limits` with the columns, operation/key-version scope, uniqueness, expiry, and index support needed for this work. No V7 was necessary; V1-V6 were not modified.
- Stage 2B already supplies a dedicated, versioned rate-limit-scope HMAC key ring. The rate limiter reuses it; there is no new key or key purpose.
- The database counter is a PostgreSQL `INSERT ... ON CONFLICT ... DO UPDATE` using database time and fixed epoch-aligned windows. Updates are atomic and saturate at limit+1.
- Counter changes run in `REQUIRES_NEW`, so they commit before the protected business operation and survive its rollback. Exceeded-limit exceptions are raised only after the counter transaction returns.
- Source IP is taken from the servlet socket peer. `Forwarded`, `X-Forwarded-For`, and similar request headers are ignored.
- The existing deployment proxy boundary is not verified. Behind a proxy, clients may share the proxy's socket-peer scope until a trusted-proxy boundary is explicitly established.

## Implemented policies and HTTP behavior

| Operation | Limit/window | Scope |
|---|---:|---|
| `POST /api/v1/auth/activate-staff` | 10 / 15 minutes | Canonicalized socket-peer IP |
| `POST /api/v1/admin/staff-accounts` | 5 / 1 hour | Authenticated ADMIN ID + HMAC of normalized target email |
| `POST /api/v1/admin/staff-accounts/{id}/activation-code` | 5 / 1 hour | Authenticated ADMIN ID + target account ID |

Activation counting occurs in a Spring MVC interceptor before JSON parsing and Bean Validation, so malformed and invalid-body POST attempts from a valid socket peer consume allowance. Unknown credentials and invalid activation/password attempts also consume allowance. Unsupported methods do not.

Exceeded limits return HTTP 429 with `Retry-After` based on the database window expiry. Rate-limit storage/enforcement failures return HTTP 503 and do not call the protected operation. Relevant success/error responses set `Cache-Control: no-store`; activation credential errors remain generic. No internal counter, scope, digest, or key values are returned.

The ADMIN reissue route preserves ADMIN authorization and the user-first, activation-code-second lock order. It revokes an existing outstanding code and issues one replacement only for eligible pending DOCTOR/MANAGER accounts. The replacement code is returned only in the no-store response; it is not placed in a URL, audit record, log, or rate-limit row.

## Counter privacy, cryptography, and transactions

- Stored rate-limit rows contain operation, key version, a versioned purpose-separated scope HMAC digest, fixed-window metadata, and a bounded request count. They contain no plaintext IP, email, or activation code.
- Existing key-separation validation prohibits reuse of the rate-limit key material for email HMAC/encryption, activation-code HMAC, or display-name encryption. Purpose and operation are included in scope derivation, preventing source-IP and ADMIN scopes from colliding across operations.
- The active key version is persisted with the corresponding digest and is used consistently for each upsert.
- Concurrent increments are atomic across requests and application instances using the same active key version. Database failure fails closed.
- A protected business rollback does not roll back the committed counter increment. The PostgreSQL suite exercised this behavior and verified no lock-order deadlock during concurrent activation/reissue.

## Bounded cleanup

`RateLimitCleanupService.deleteExpiredBatch()` is a callable transactional operation. It selects expired records in expiry/id order, locks with `FOR UPDATE SKIP LOCKED`, and deletes at most 1,000 per execution. Active records are not selected. No scheduler was added; a future operator-controlled scheduling decision is required.

## Disposable PostgreSQL isolation evidence

Before Flyway or tests, the Stage 2E runner positively verified:

- Host: `127.0.0.1` (loopback only)
- Port: `63196`
- Database: `medichannel_stage2e_d82e39bbcf72`
- Server: PostgreSQL 18.6
- Unique data directory: `C:\Users\PPS - IT\AppData\Local\Temp\medichannel-stage2e-postgres-81e870dfa6194a67a9721f1a7432fbe5\data`
- Isolation: newly initialized `initdb` cluster under a unique temporary directory; the dedicated database had zero public tables before migrations.

The Java test repeated checks for the database name, host, port, and data directory. Flyway applied V1-V6 successfully to this empty disposable database. No connection was made to `medichannel_dev`, another pre-existing database, a shared database, or production.

## Test results

1. `& .\backend\scripts\test-stage2e-postgres.ps1`
   - **Passed:** 11 PostgreSQL integration tests
   - **Failed / errors / skipped:** 0 / 0 / 0
   - **Build:** SUCCESS
   - Covered limit thresholds, limit+1 saturation, database-window reset, malformed activation POST accounting, concurrent increments, scope separation, HMAC/key-version handling, absence of plaintext limiter data, counter persistence after business rollback, fail-closed storage errors, endpoint `Retry-After`/no-store behavior, bounded cleanup, and concurrent activation/reissue lock ordering.

2. `& .\backend\scripts\test-stage2d-postgres.ps1` (rerun after the final Stage 2E changes)
   - **Passed:** 1 migration test, 8 activation PostgreSQL integration tests, and 186 focused authentication/security/provisioning regression tests (195 executions total)
   - **Failed / errors / skipped:** 0 / 0 / 0
   - **Build:** SUCCESS
   - Reconfirmed V1-V6 fixture compatibility, activation success/rollback/concurrency, CUSTOMER authentication, pending staff login rejection, and ADMIN/MANAGER restrictions.

3. `Set-Location backend; .\mvnw.cmd '-Dtest=StaffActivationControllerTest,SecurityConfigAuthorizationTest' test`
   - **Passed:** 45 tests; 0 failures, errors, or skips.
   - This focused MVC/auth run overlaps the regression selection above and is not added to its total.

The first Stage 2D rerun after introducing MVC interception exposed missing limiter beans in a test-slice context (55 context-load errors). The wiring was adjusted so the interceptor is registered when the limiter service is available; the focused run and final complete regression run then passed. This was a test-context wiring issue, not a PostgreSQL or application behavior failure.

The bounded Stage 2E security review found no actionable vulnerabilities in the reviewed changes.

## Cleanup and remaining limitations

After each PostgreSQL runner, the test connection count was zero. The runner stopped its disposable PostgreSQL server, confirmed it was no longer running, and removed only its unique temporary data directory. No test process remains attached to the disposable database. The final Stage 2E runner reported cleanup confirmed.

Remaining operational/unverified items:

- Proxy topology and any trusted-proxy boundary are unknown. Do not trust forwarded headers until that boundary is verified; proxy clients may share a socket-peer limit.
- Every live application instance must use the same active rate-limit key version. A mixed-version rollout partitions counters. Coordinate key rotation across all instances at a UTC hourly boundary and avoid mixed-version traffic while a window is active.
- Cleanup is callable but not scheduled; scheduling needs an explicit operational owner and bounded cadence.
- Existing local/shared/production databases, live multi-instance behavior, deployment, and actual proxy behavior were not accessed or verified.
- The assignment-wide healthcare workflows and 30-case test evidence remain outside this stage.

## Changed files

- Backend: `backend/src/main/java/com/medichannel/backend/config/RateLimitWebMvcConfiguration.java`, `StaffActivationRateLimitInterceptor.java`, `SecurityConfig.java`; controllers `AdminStaffAccountController.java`, `StaffActivationController.java`; `UserRepository.java`; services `AdminStaffAccountService.java`, `RateLimitCleanupService.java`, `RateLimitCounterService.java`, `RateLimitEnforcementService.java`, `RateLimitPurpose.java`, `RateLimitExceededException.java`, `RateLimitStoreUnavailableException.java`, `StaffAccountCreationAuditWriter.java`; DTO `ReissuedStaffActivationCodeResponse.java`.
- Tests and runner: `backend/src/test/java/com/medichannel/backend/RateLimitPostgresIntegrationTest.java`, `StaffActivationPostgresIntegrationTest.java`, `backend/src/test/java/com/medichannel/backend/config/AdminStaffAccountControllerTest.java`, `StaffActivationControllerTest.java`, `backend/src/test/java/com/medichannel/backend/service/AdminStaffAccountServiceTest.java`, and `backend/scripts/test-stage2e-postgres.ps1`.
- Engineering records: `current-state.md`, `progress.md`, `implementation-roadmap.md`, `decision-log.md`, `technical-debt.md`, and this report.

No CI/CD, deployment, hosting, infrastructure, migration, commit, or push changes were made.
