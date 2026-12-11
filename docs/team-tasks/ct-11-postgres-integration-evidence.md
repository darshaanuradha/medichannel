# CT-11 PostgreSQL Integration Evidence

## Scope
Real PostgreSQL 18.6 transactional integration verification for **CT-11 — Persistent login lockout and revocation integration** (`FR-02`, `BR-10`), documented separately from Mockito unit and `@WebMvcTest` suites.

## Execution Environment & Isolation
- **Database engine:** PostgreSQL 18.6 (`localhost:5432`)
- **Disposable target:** Isolated database `medichannel_ct11_it_20261208220714_3789` created dynamically by `backend/run-postgres-it.ps1`, migrated from scratch via Flyway `V1`–`V7`, validated by Hibernate `spring.jpa.hibernate.ddl-auto=validate` across all 14 JPA repositories, and dropped immediately in the `finally` block (`medichannel_dev` was untouched).
- **Secrets hygiene:** Ephemeral RSA-2048 keypair, AES-256 key, and HMAC key generated in-memory at test runtime; zero secrets written to disk or repository.
- **Test class:** `backend/src/test/java/com/medichannel/backend/integration/PersistentAuthLockoutAndRevocationIT.java` (`@Tag("postgres-integration")`, gated by `MEDICHANNEL_PG_IT_URL`).
- **Command:** `powershell -ExecutionPolicy Bypass -File "medichannel\backend\run-postgres-it.ps1"`

## Verified PostgreSQL Integration Scenarios (5 passed, 0 failed, 0 errors, 0 skipped)
1. **Persistent 5-failure lockout (`fiveFailuresPersistFifteenMinuteLockoutAndRejectValidPasswordWithGenericError`)**
   - Verified 4 consecutive wrong-password HTTP logins persist `failed_login_attempts = 1..4` with `locked = false`, `locked_until = NULL`, returning `401` with generic `"Invalid email or password"`.
   - Verified 5th failure persists `failed_login_attempts = 5`, `locked = true`, and `locked_until` ~15 minutes ahead (`TIMESTAMPTZ`), with no lockout disclosure in the response body.
   - Verified subsequent login with the valid password while locked returns `401` with the same generic error and leaves `failed_login_attempts = 5` unchanged.
2. **Exact 15-minute UTC & `Asia/Colombo` boundary (`exactFifteenMinuteBoundaryInUtcAndColomboPermitsResetInPostgreSql`)**
   - Verified `locked_until` stored via `+05:30` (`Asia/Colombo`) 3 seconds in the future still blocks valid login.
   - Verified `locked_until` at/past the exact boundary unlocks the account, permits valid login, and persists reset (`failed_login_attempts = 0`, `locked = false`, `locked_until = NULL`).
   - Verified expired lock followed by a wrong password resets to `0` and persists `failed_login_attempts = 1`, `locked = false`, `locked_until = NULL`.
3. **PostgreSQL `FOR UPDATE` concurrency & race safety (`concurrentFailuresNeverExceedFiveAndConcurrentFailureSuccessRaceIsSerializedByForUpdate`)**
   - Executed 10 simultaneous wrong-password threads behind a `CyclicBarrier` against a fresh customer: all 10 rejected with `BadCredentialsException`, zero deadlocks/lost updates, final persisted DB state strictly `failed_login_attempts = 5`, `locked = true`, `locked_until IS NOT NULL`.
   - Executed a simultaneous 5th-failure vs valid-password race at 4 prior failures: PostgreSQL row locking serialized the pair into a consistent state (either `(5, locked=true)` with valid login rejected, or `(1, locked=false)` after valid reset + subsequent wrong attempt).
4. **Inactive account handling (`inactiveCustomerIsRejectedWithoutMutatingPersistedLockoutState`)**
   - Verified `active = false` customer is rejected with generic `"Invalid email or password"` on both valid and invalid passwords without modifying `failed_login_attempts`, `locked`, or `locked_until`.
5. **Logout revocation persistence, concurrency, JTI-only storage & full restart survival (`logoutRevocationAndLockoutSurviveFullSpringRestartAndStoreOnlyJti`)**
   - Verified `POST /api/v1/auth/logout` persists strictly `jti`, `revoked_at`, and `expires_at` in `public.revoked_tokens` (raw JWT string never stored).
   - Verified 4 simultaneous duplicate revocations succeed cleanly via `ON CONFLICT (jti) DO NOTHING` leaving exactly 1 row.
   - Booted a brand-new independent Spring Boot `ApplicationContext` (`HikariPool-2`, ephemeral Tomcat port) against the same PostgreSQL database and confirmed:
     - `RevokedTokenService.isRevoked(jti)` remains `true` after restart.
     - `JwtAuthenticationFilter` rejects both the revoked JWT (`401`) and an expired RS256 JWT (`401`).
     - A previously locked customer remains locked (`failed_login_attempts = 5`, `locked = true`) and rejects valid login after restart.

## Separate Unit / MVC / Frontend Verification
- **Backend unit & `@WebMvcTest` suite** (`.\mvnw.cmd test "-Dtest=!BackendApplicationTests"`): `307` passed (`PersistentAuthLockoutAndRevocationIT` cleanly skipped when `MEDICHANNEL_PG_IT_URL` is unset).
- **Frontend auth BFF route tests** (`npm.cmd test -- tests/auth-routes.test.ts`): `10` passed (`137` total across 13 frontend Vitest suites).
