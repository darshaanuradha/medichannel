package com.medichannel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.StaffActivationCode;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.StaffActivationCodeRepository;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.ActivationCodeHmacService;
import com.medichannel.backend.service.EmailEncryptionService;
import com.medichannel.backend.service.EmailHmacService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RateLimitCleanupService;
import com.medichannel.backend.service.RateLimitEnforcementService;
import com.medichannel.backend.service.RateLimitPurpose;
import com.medichannel.backend.service.RateLimitScopeHmacService;
import com.medichannel.backend.service.StaffDisplayNameEncryptionService;
import com.medichannel.backend.service.VersionedDigest;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(
        properties = {
            "logging.level.org.springframework.boot.autoconfigure.security.servlet."
                    + "UserDetailsServiceAutoConfiguration=ERROR",
            "spring.security.user.password=${random.value}"
        })
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RateLimitPostgresIntegrationTest {

    private static final String EMAIL_DOMAIN = "example.invalid";
    private static final String PRIVATE_KEY_PEM;
    private static final String PUBLIC_KEY_PEM;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            PRIVATE_KEY_PEM =
                    "-----BEGIN PRIVATE KEY-----\n"
                            + Base64.getMimeEncoder(64, new byte[]{'\n'})
                                    .encodeToString(keyPair.getPrivate().getEncoded())
                            + "\n-----END PRIVATE KEY-----";
            PUBLIC_KEY_PEM =
                    "-----BEGIN PUBLIC KEY-----\n"
                            + Base64.getMimeEncoder(64, new byte[]{'\n'})
                                    .encodeToString(keyPair.getPublic().getEncoded())
                            + "\n-----END PUBLIC KEY-----";
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        verifyDisposableDatabaseBeforeSpringStarts();
        registry.add("spring.datasource.url",
                () -> requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_URL"));
        registry.add("spring.datasource.username",
                () -> requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_USERNAME"));
        registry.add("spring.datasource.password", () -> "");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "16");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.locations", () -> "classpath:db/migration");
        registry.add("medichannel.security.email-encryption.key",
                () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        registry.add("medichannel.security.clinical-encryption.key",
                () -> "BAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQ=");
        registry.add("medichannel.security.email-hmac.key",
                () -> "synthetic-stage2e-integration-email-hmac-key-material");
        registry.add("medichannel.security.staff-activation-hmac.active-key-version",
                () -> "1");
        registry.add("medichannel.security.staff-activation-hmac.key-ring",
                () -> "1=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=");
        registry.add("medichannel.security.staff-display-name-encryption.active-key-version",
                () -> "1");
        registry.add("medichannel.security.staff-display-name-encryption.key-ring",
                () -> "1=AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=");
        registry.add("medichannel.security.rate-limit-scope-hmac.active-key-version",
                () -> "1");
        registry.add("medichannel.security.rate-limit-scope-hmac.key-ring",
                () -> "1=AwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwM=");
        registry.add("medichannel.security.jwt.private-key-pem",
                () -> PRIVATE_KEY_PEM);
        registry.add("medichannel.security.jwt.public-key-pem",
                () -> PUBLIC_KEY_PEM);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StaffActivationCodeRepository activationCodeRepository;

    @Autowired
    private RateLimitEnforcementService rateLimitEnforcementService;

    @Autowired
    private RateLimitScopeHmacService rateLimitScopeHmacService;

    @Autowired
    private RateLimitCleanupService rateLimitCleanupService;

    @Autowired
    private ActivationCodeHmacService activationCodeHmacService;

    @Autowired
    private EmailEncryptionService emailEncryptionService;

    @Autowired
    private EmailHmacService emailHmacService;

    @Autowired
    private StaffDisplayNameEncryptionService displayNameEncryptionService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;

    @BeforeAll
    void verifyDisposableClusterIdentity() {
        assertEquals(
                "127.0.0.1",
                jdbcTemplate.queryForObject(
                        "SELECT host(inet_server_addr())", String.class));
        assertEquals(
                requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_DATABASE"),
                jdbcTemplate.queryForObject("SELECT current_database()", String.class));
        assertEquals(
                Integer.parseInt(requiredEnvironmentValue(
                        "MEDICHANNEL_TEST_POSTGRES_PORT")),
                jdbcTemplate.queryForObject("SELECT inet_server_port()", Integer.class));
        assertEquals(
                normalizedPath(requiredEnvironmentValue(
                        "MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY")),
                normalizedPath(jdbcTemplate.queryForObject(
                        "SELECT current_setting('data_directory')", String.class)));
        assertEquals(
                6,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM public.flyway_schema_history "
                                + "WHERE success AND version IN ('1','2','3','4','5','6')",
                        Integer.class));
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
        jdbcTemplate.update("DELETE FROM public.staff_activation_rate_limits");
        // V11 makes audit_logs append-only; the purge flag allows cleanup of this disposable database.
        jdbcTemplate.execute("DO $$ BEGIN PERFORM set_config('medichannel.audit_purge', 'on', true); "
                + "DELETE FROM public.audit_logs; END $$");
        jdbcTemplate.update("DELETE FROM public.staff_activation_codes");
        jdbcTemplate.update("DELETE FROM public.users");
    }

    @AfterEach
    void restoreRateLimitTableIfRenamed() {
        Integer renamedTableExists = jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.staff_activation_rate_limits_test_unavailable') "
                        + "IS NOT NULL",
                Boolean.class) ? 1 : 0;
        if (renamedTableExists == 1) {
            jdbcTemplate.execute(
                    "ALTER TABLE public.staff_activation_rate_limits_test_unavailable "
                            + "RENAME TO staff_activation_rate_limits");
        }
    }

    @Test
    void activationCountsUnknownCredentialsBySocketPeerAndSaturatesAtLimitPlusOne()
            throws Exception {
        for (int attempt = 1; attempt <= 10; attempt++) {
            activationRequest(
                    "unknown-" + attempt + "@" + EMAIL_DOMAIN,
                    "synthetic-invalid-code-" + attempt,
                    "203.0.113." + attempt)
                    .andExpect(status().isBadRequest());
        }

        MvcResult blocked = activationRequest(
                "different-unknown@" + EMAIL_DOMAIN,
                "synthetic-invalid-code-eleven",
                "198.51.100.77")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();
        long retryAfter = Long.parseLong(
                blocked.getResponse().getHeader("Retry-After"));
        assertTrue(retryAfter >= 1 && retryAfter <= 900);
        activationRequest(
                "another-unknown@" + EMAIL_DOMAIN,
                "synthetic-invalid-code-twelve",
                "192.0.2.88")
                .andExpect(status().isTooManyRequests());

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ACTIVATION_ATTEMPT'",
                Integer.class));
        assertEquals(11, jdbcTemplate.queryForObject(
                "SELECT request_count FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ACTIVATION_ATTEMPT'",
                Long.class));
        assertRateLimitRecordContainsNoPlaintext(
                "127.0.0.1",
                "unknown-1@" + EMAIL_DOMAIN,
                "synthetic-invalid-code-eleven");
    }

    @Test
    void malformedActivationRequestsAreCountedBeforeBodyValidation() throws Exception {
        for (int attempt = 1; attempt <= 10; attempt++) {
            mockMvc.perform(post("/api/v1/auth/activate-staff")
                            .with(request -> {
                                request.setRemoteAddr("198.51.100.45");
                                return request;
                            })
                            .contentType(APPLICATION_JSON)
                            .content("{"))
                    .andExpect(status().isBadRequest());
        }

        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.45");
                            return request;
                        })
                        .contentType(APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")));

        assertEquals(11, jdbcTemplate.queryForObject(
                "SELECT request_count FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ACTIVATION_ATTEMPT'",
                Long.class));
    }

    @Test
    void activationStartsANewFixedWindowAfterThePreviousBucketExpires()
            throws Exception {
        for (int attempt = 1; attempt <= 10; attempt++) {
            activationRequest(
                    "expired-" + attempt + "@" + EMAIL_DOMAIN,
                    "synthetic-expired-code-" + attempt,
                    "203.0.113.1")
                    .andExpect(status().isBadRequest());
        }
        jdbcTemplate.update("""
                UPDATE public.staff_activation_rate_limits
                SET window_start = window_start - INTERVAL '1 hour',
                    expires_at = expires_at - INTERVAL '1 hour'
                WHERE operation = 'ACTIVATION_ATTEMPT'
                """);

        activationRequest(
                "after-window@" + EMAIL_DOMAIN,
                "synthetic-new-window-code",
                "203.0.113.2")
                .andExpect(status().isBadRequest());

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT request_count FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ACTIVATION_ATTEMPT' "
                        + "AND expires_at > statement_timestamp()",
                Long.class));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ACTIVATION_ATTEMPT'",
                Integer.class));
    }

    @Test
    void concurrentRequestsUseAtomicIndependentTransactionsAndSaturate() throws Exception {
        int requestCount = 24;
        ExecutorService executor = Executors.newFixedThreadPool(12);
        CountDownLatch ready = new CountDownLatch(12);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> responses = new ArrayList<>();
        try {
            for (int index = 0; index < requestCount; index++) {
                responses.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("rate-limit start barrier timed out");
                    }
                    try {
                        rateLimitEnforcementService.check(
                                RateLimitPurpose.ACTIVATION_ATTEMPT,
                                "synthetic-admin:synthetic-target-hmac");
                        return true;
                    } catch (com.medichannel.backend.service.RateLimitExceededException exception) {
                        return false;
                    }
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            int allowed = 0;
            int denied = 0;
            for (Future<Boolean> response : responses) {
                if (response.get(20, TimeUnit.SECONDS)) {
                    allowed++;
                } else {
                    denied++;
                }
            }

            assertEquals(10, allowed);
            assertEquals(14, denied);
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM public.staff_activation_rate_limits "
                            + "WHERE operation = 'ACTIVATION_ATTEMPT'",
                    Integer.class));
            assertEquals(11, jdbcTemplate.queryForObject(
                    "SELECT request_count FROM public.staff_activation_rate_limits "
                            + "WHERE operation = 'ACTIVATION_ATTEMPT'",
                    Long.class));
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void operationAndAdministratorTargetScopesRemainIndependentAndVersioned() {
        String scope = "synthetic-admin:synthetic-target";
        rateLimitEnforcementService.check(RateLimitPurpose.ADMIN_STAFF_CREATE, scope);
        rateLimitEnforcementService.check(RateLimitPurpose.ADMIN_ACTIVATION_REISSUE, scope);
        rateLimitEnforcementService.check(
                RateLimitPurpose.ADMIN_ACTIVATION_REISSUE,
                "different-admin:different-target");

        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.staff_activation_rate_limits",
                Integer.class));
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.staff_activation_rate_limits "
                        + "WHERE key_version = 1 AND octet_length(scope_digest) = 32",
                Integer.class));
        assertRateLimitRecordContainsNoPlaintext(
                "synthetic-admin",
                "synthetic-target",
                "different-admin");
    }

    @Test
    void staffCreationRateLimitUsesNormalizedEmailHmacScope() throws Exception {
        long adminId = createAdmin();
        String token = adminToken(adminId);

        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(createRequest("DoctorOne@example.invalid")))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")));

        for (int attempt = 2; attempt <= 5; attempt++) {
            mockMvc.perform(post("/api/v1/admin/staff-accounts")
                            .header("Authorization", "Bearer " + token)
                            .contentType(APPLICATION_JSON)
                            .content(createRequest("doctorone@example.invalid")))
                    .andExpect(status().isConflict());
        }

        MvcResult blocked = mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(createRequest("DOCTORONE@example.invalid")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();
        long retryAfter = Long.parseLong(
                blocked.getResponse().getHeader("Retry-After"));
        assertTrue(retryAfter >= 1 && retryAfter <= 3600);

        assertEquals(6, jdbcTemplate.queryForObject(
                "SELECT request_count FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ADMIN_STAFF_CREATE'",
                Long.class));
        assertRateLimitRecordContainsNoPlaintext(
                "doctorone@example.invalid",
                emailHmacService.computeEmailHmac("doctorone@example.invalid"));
    }

    @Test
    void activationCodeReissueRevokesPreviousCodeAndIsRateLimitedByAdminAndTarget()
            throws Exception {
        long adminId = createAdmin();
        String token = adminToken(adminId);
        Fixture target = createPendingStaff("reissue");

        for (int attempt = 0; attempt < 5; attempt++) {
            mockMvc.perform(post(
                            "/api/v1/admin/staff-accounts/"
                                    + target.userId()
                                    + "/activation-code")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(header().string(
                            "Cache-Control",
                            org.hamcrest.Matchers.containsString("no-store")))
                    .andExpect(jsonPath("$.staffAccountId").value(target.userId()))
                    .andExpect(jsonPath("$.activationCode").isNotEmpty());
        }

        MvcResult blocked = mockMvc.perform(post(
                        "/api/v1/admin/staff-accounts/"
                                + target.userId()
                                + "/activation-code")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();
        long retryAfter = Long.parseLong(
                blocked.getResponse().getHeader("Retry-After"));
        assertTrue(retryAfter >= 1 && retryAfter <= 3600);

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.staff_activation_codes "
                        + "WHERE user_id = ? AND consumed_at IS NULL AND revoked_at IS NULL",
                Integer.class,
                target.userId()));
        assertEquals(5, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.audit_logs "
                        + "WHERE action = 'STAFF_ACTIVATION_CODE_REISSUED' "
                        + "AND user_id = ? AND entity_id = ?",
                Integer.class,
                adminId,
                target.userId()));
        assertEquals(6, jdbcTemplate.queryForObject(
                "SELECT request_count FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ADMIN_ACTIVATION_REISSUE'",
                Long.class));
        assertRateLimitRecordContainsNoPlaintext(
                target.activationCode(),
                target.email());
    }

    @Test
    void failedActivationBusinessTransactionDoesNotRollbackRateLimitAttempt()
            throws Exception {
        Fixture target = createPendingStaff("rollback");
        jdbcTemplate.execute("""
                CREATE FUNCTION public.test_fail_rate_limited_password_update()
                RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.password_hash IS DISTINCT FROM OLD.password_hash THEN
                        RAISE EXCEPTION 'test-only password update failure';
                    END IF;
                    RETURN NEW;
                END;
                $$;
                CREATE TRIGGER test_fail_rate_limited_password_update
                BEFORE UPDATE ON public.users
                FOR EACH ROW
                EXECUTE FUNCTION public.test_fail_rate_limited_password_update();
                """);

        try {
            mockMvc.perform(post("/api/v1/auth/activate-staff")
                            .contentType(APPLICATION_JSON)
                            .content("""
                                    {
                                      "email":"%s",
                                      "activationCode":"%s",
                                      "password":"Permanent-Password1"
                                    }
                                    """.formatted(target.email(), target.activationCode())))
                    .andExpect(status().isInternalServerError())
                    .andExpect(header().string(
                            "Cache-Control",
                            org.hamcrest.Matchers.containsString("no-store")));
        } finally {
            jdbcTemplate.execute(
                    "DROP TRIGGER IF EXISTS test_fail_rate_limited_password_update "
                            + "ON public.users");
            jdbcTemplate.execute(
                    "DROP FUNCTION IF EXISTS public.test_fail_rate_limited_password_update()");
        }

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT request_count FROM public.staff_activation_rate_limits "
                        + "WHERE operation = 'ACTIVATION_ATTEMPT'",
                Long.class));
        assertEquals(
                AccountStatus.PENDING_ACTIVATION,
                userRepository.findById(target.userId()).orElseThrow().getAccountStatus());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.audit_logs "
                        + "WHERE action = 'STAFF_ACCOUNT_ACTIVATED' AND user_id = ?",
                Integer.class,
                target.userId()));
    }

    @Test
    void concurrentActivationAndReissueShareUserThenCodeLockOrderWithoutDeadlock()
            throws Exception {
        long adminId = createAdmin();
        String token = adminToken(adminId);
        Fixture target = createPendingStaff("lock-order");

        Connection lockHolder = dataSource.getConnection();
        lockHolder.setAutoCommit(false);
        try (PreparedStatement lockUser = lockHolder.prepareStatement(
                "SELECT id FROM public.users WHERE id = ? FOR UPDATE")) {
            lockUser.setLong(1, target.userId());
            try (ResultSet resultSet = lockUser.executeQuery()) {
                assertTrue(resultSet.next());
            }
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<MvcResult> activation = executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("activation start barrier timed out");
                }
                return mockMvc.perform(post("/api/v1/auth/activate-staff")
                                .contentType(APPLICATION_JSON)
                                .content("""
                                        {
                                          "email":"%s",
                                          "activationCode":"%s",
                                          "password":"Permanent-Password1"
                                        }
                                        """.formatted(target.email(), target.activationCode())))
                        .andReturn();
            });
            Future<MvcResult> reissue = executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("reissue start barrier timed out");
                }
                return mockMvc.perform(post(
                                "/api/v1/admin/staff-accounts/"
                                        + target.userId()
                                        + "/activation-code")
                                .header("Authorization", "Bearer " + token))
                        .andReturn();
            });

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            assertEquals(2, awaitUserRowLockWaiters());
            lockHolder.commit();

            int activationStatus = activation.get(20, TimeUnit.SECONDS)
                    .getResponse().getStatus();
            int reissueStatus = reissue.get(20, TimeUnit.SECONDS)
                    .getResponse().getStatus();
            assertTrue(
                    (activationStatus == 204 && reissueStatus == 400)
                            || (activationStatus == 400 && reissueStatus == 200),
                    "Activation and reissue must serialize without both succeeding");

            String accountStatus = jdbcTemplate.queryForObject(
                    "SELECT account_status FROM public.users WHERE id = ?",
                    String.class,
                    target.userId());
            if ("ACTIVE".equals(accountStatus)) {
                assertEquals(0, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM public.staff_activation_codes "
                                + "WHERE user_id = ? AND consumed_at IS NULL "
                                + "AND revoked_at IS NULL",
                        Integer.class,
                        target.userId()));
                assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM public.audit_logs "
                                + "WHERE action = 'STAFF_ACCOUNT_ACTIVATED' "
                                + "AND entity_id = ?",
                        Integer.class,
                        target.userId()));
            } else {
                assertEquals("PENDING_ACTIVATION", accountStatus);
                assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM public.staff_activation_codes "
                                + "WHERE user_id = ? AND consumed_at IS NULL "
                                + "AND revoked_at IS NULL",
                        Integer.class,
                        target.userId()));
                assertEquals(1, jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM public.audit_logs "
                                + "WHERE action = 'STAFF_ACTIVATION_CODE_REISSUED' "
                                + "AND entity_id = ?",
                        Integer.class,
                        target.userId()));
            }
        } finally {
            if (!lockHolder.getAutoCommit()) {
                lockHolder.rollback();
            }
            lockHolder.close();
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void databaseFailureReturns503BeforeProtectedActivationRuns() throws Exception {
        jdbcTemplate.execute(
                "ALTER TABLE public.staff_activation_rate_limits "
                        + "RENAME TO staff_activation_rate_limits_test_unavailable");

        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"unavailable@example.invalid",
                                  "activationCode":"synthetic-code",
                                  "password":"Permanent-Password1"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")));

        jdbcTemplate.execute(
                "ALTER TABLE public.staff_activation_rate_limits_test_unavailable "
                        + "RENAME TO staff_activation_rate_limits");
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.users "
                        + "WHERE email_hmac = ?",
                Integer.class,
                emailHmacService.computeEmailHmac("unavailable@example.invalid")));
    }

    @Test
    void cleanupDeletesAtMostOneThousandExpiredRowsAndKeepsActiveRows() {
        OffsetDateTime oldWindowStart = OffsetDateTime.now().minusHours(3);
        OffsetDateTime oldExpiresAt = OffsetDateTime.now().minusHours(2);
        for (int index = 0; index < 1001; index++) {
            VersionedDigest digest = rateLimitScopeHmacService.computeForActiveKey(
                    RateLimitPurpose.ADMIN_STAFF_CREATE,
                    "cleanup-synthetic-scope-" + index);
            jdbcTemplate.update(
                    """
                    INSERT INTO public.staff_activation_rate_limits (
                        operation, key_version, scope_digest,
                        window_start, request_count, expires_at
                    ) VALUES (?, ?, ?, ?, 1, ?)
                    """,
                    RateLimitPurpose.ADMIN_STAFF_CREATE.name(),
                    digest.keyVersion(),
                    digest.digest(),
                    oldWindowStart,
                    oldExpiresAt);
        }
        rateLimitEnforcementService.check(
                RateLimitPurpose.ADMIN_STAFF_CREATE,
                "active-cleanup-synthetic-scope");

        assertEquals(1000, rateLimitCleanupService.deleteExpiredBatch());
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.staff_activation_rate_limits "
                        + "WHERE expires_at <= statement_timestamp()",
                Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.staff_activation_rate_limits "
                        + "WHERE expires_at > statement_timestamp()",
                Integer.class));
    }

    private org.springframework.test.web.servlet.ResultActions activationRequest(
            String email,
            String activationCode,
            String forwardedAddress) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/activate-staff")
                .header("X-Forwarded-For", forwardedAddress)
                .contentType(APPLICATION_JSON)
                .content("""
                        {
                          "email":"%s",
                          "activationCode":"%s",
                          "password":"Permanent-Password1"
                        }
                        """.formatted(email, activationCode)));
    }

    private long createAdmin() {
        return createUser(
                "admin-" + System.nanoTime() + "@" + EMAIL_DOMAIN,
                "ADMIN",
                AccountStatus.ACTIVE);
    }

    private String adminToken(long adminId) {
        return jwtService.generateToken(Long.toString(adminId), "ADMIN");
    }

    private long createUser(String email, String role, AccountStatus status) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        User user = new User();
        user.setEmailCiphertext(emailEncryptionService.encrypt(normalizedEmail));
        user.setEmailHmac(emailHmacService.computeEmailHmac(normalizedEmail));
        user.setPasswordHash(passwordEncoder.encode("Synthetic-Password1!"));
        user.setRole(role);
        user.setAccountStatus(status);
        return userRepository.saveAndFlush(user).getId();
    }

    private Fixture createPendingStaff(String suffix) {
        String email = "staff-" + suffix + "-" + System.nanoTime() + "@" + EMAIL_DOMAIN;
        String activationCode = "synthetic-" + suffix + "-" + System.nanoTime();
        long userId = createUser(email, "DOCTOR", AccountStatus.PENDING_ACTIVATION);
        jdbcTemplate.update(
                "UPDATE public.users SET display_name_ciphertext = ? WHERE id = ?",
                displayNameEncryptionService.encrypt(userId, "Synthetic Staff " + suffix),
                userId);

        VersionedDigest digest =
                activationCodeHmacService.computeForActiveKey(activationCode);
        StaffActivationCode code = new StaffActivationCode();
        code.setUserId(userId);
        code.setIssuedByUserId(userId);
        code.setCodeHmac(digest.digest());
        code.setKeyVersion(digest.keyVersion());
        OffsetDateTime now = OffsetDateTime.now();
        code.setCreatedAt(now.minusMinutes(1));
        code.setExpiresAt(now.plusHours(24));
        activationCodeRepository.saveAndFlush(code);
        return new Fixture(userId, email, activationCode);
    }

    private void assertRateLimitRecordContainsNoPlaintext(String... forbiddenValues) {
        String stored = jdbcTemplate.queryForObject(
                "SELECT COALESCE(string_agg(to_jsonb(limits)::text, ' '), '') "
                        + "FROM public.staff_activation_rate_limits limits",
                String.class);
        for (String forbiddenValue : forbiddenValues) {
            assertFalse(stored.contains(forbiddenValue));
        }
    }

    private int awaitUserRowLockWaiters() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        int waiterCount;
        do {
            waiterCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM pg_stat_activity "
                            + "WHERE datname = current_database() "
                            + "AND pid <> pg_backend_pid() "
                            + "AND wait_event_type = 'Lock' "
                            + "AND query ILIKE '%users%'",
                    Integer.class);
            if (waiterCount == 2) {
                return waiterCount;
            }
            Thread.yield();
        } while (System.nanoTime() < deadline);
        return waiterCount;
    }

    private static String createRequest(String email) {
        return """
                {"displayName":"Synthetic Doctor","email":"%s","role":"DOCTOR"}
                """.formatted(email);
    }

    private static String normalizedPath(String path) {
        return Path.of(path).toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
    }

    private static void verifyDisposableDatabaseBeforeSpringStarts() {
        String databaseName = requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_DATABASE");
        int port = Integer.parseInt(requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_PORT"));
        String url = requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_URL");
        String username = requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_USERNAME");
        Path clusterRoot = Path.of(requiredEnvironmentValue(
                "MEDICHANNEL_TEST_POSTGRES_CLUSTER_ROOT")).toAbsolutePath().normalize();
        Path dataDirectory = Path.of(requiredEnvironmentValue(
                "MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY")).toAbsolutePath().normalize();
        boolean safeDataDirectory = clusterRoot.getFileName().toString()
                .startsWith("medichannel-stage2e-postgres-")
                && dataDirectory.equals(clusterRoot.resolve("data").toAbsolutePath().normalize())
                && "data".equalsIgnoreCase(dataDirectory.getFileName().toString());

        if (!databaseName.startsWith("medichannel_stage2e_")
                || !url.equals("jdbc:postgresql://127.0.0.1:" + port + "/" + databaseName)
                || !safeDataDirectory) {
            throw new IllegalStateException("Disposable PostgreSQL test identity is invalid");
        }

        try (Connection connection = DriverManager.getConnection(url, username, "");
                Statement statement = connection.createStatement();
                ResultSet identity = statement.executeQuery(
                        "SELECT current_database(), host(inet_server_addr()), "
                                + "inet_server_port(), current_setting('data_directory'), "
                                + "current_setting('server_version_num')::integer / 10000")) {
            if (!identity.next()
                    || !databaseName.equals(identity.getString(1))
                    || !"127.0.0.1".equals(identity.getString(2))
                    || port != identity.getInt(3)
                    || !normalizedPath(dataDirectory.toString())
                            .equals(normalizedPath(identity.getString(4)))
                    || identity.getInt(5) != 18) {
                throw new IllegalStateException(
                        "PostgreSQL connection identity does not match the disposable cluster");
            }
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Unable to verify disposable PostgreSQL identity", exception);
        }

        try (Connection connection = DriverManager.getConnection(url, username, "");
                Statement statement = connection.createStatement();
                ResultSet tables = statement.executeQuery(
                        "SELECT COUNT(*) FROM pg_tables WHERE schemaname = 'public'")) {
            if (!tables.next() || tables.getInt(1) != 0) {
                throw new IllegalStateException(
                        "The disposable PostgreSQL database must be empty before migrations");
            }
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Unable to verify the disposable database is empty", exception);
        }
    }

    private static String requiredEnvironmentValue(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Required disposable PostgreSQL test setting is missing: " + name);
        }
        return value;
    }

    private record Fixture(long userId, String email, String activationCode) {
    }
}
