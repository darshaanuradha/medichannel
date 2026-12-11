package com.medichannel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.dto.ActivateStaffRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.StaffActivationCode;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.StaffActivationCodeRepository;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.ActivationCodeHmacService;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.EmailEncryptionService;
import com.medichannel.backend.service.EmailHmacService;
import com.medichannel.backend.service.StaffActivationService;
import com.medichannel.backend.service.StaffDisplayNameEncryptionService;
import com.medichannel.backend.service.JwtService;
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
import java.nio.file.Path;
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
class StaffActivationPostgresIntegrationTest {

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
                                    .encodeToString(
                                            keyPair.getPrivate().getEncoded())
                            + "\n-----END PRIVATE KEY-----";
            PUBLIC_KEY_PEM =
                    "-----BEGIN PUBLIC KEY-----\n"
                            + Base64.getMimeEncoder(64, new byte[]{'\n'})
                                    .encodeToString(
                                            keyPair.getPublic().getEncoded())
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.locations", () -> "classpath:db/migration");
        registry.add("medichannel.security.email-encryption.key",
                () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        registry.add("medichannel.security.clinical-encryption.key",
                () -> "BAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQ=");
        registry.add("medichannel.security.email-hmac.key",
                () -> "synthetic-d24-integration-email-hmac-key-material");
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
    private AuditLogRepository auditLogRepository;

    @Autowired
    private StaffActivationService staffActivationService;

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ActivationCodeHmacService activationCodeHmacService;

    @Autowired
    private EmailHmacService emailHmacService;

    @Autowired
    private EmailEncryptionService emailEncryptionService;

    @Autowired
    private StaffDisplayNameEncryptionService displayNameEncryptionService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;

    @BeforeAll
    void verifyDisposableClusterIdentity() {
        assertEquals("127.0.0.1",
                jdbcTemplate.queryForObject(
                        "SELECT host(inet_server_addr())",
                        String.class));
        String actualDataDirectory = jdbcTemplate.queryForObject(
                "SELECT current_setting('data_directory')",
                String.class);
        assertEquals(
                Path.of(requiredEnvironmentValue(
                                "MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY"))
                        .toAbsolutePath()
                        .normalize()
                        .toString()
                        .toLowerCase(Locale.ROOT),
                Path.of(actualDataDirectory)
                        .toAbsolutePath()
                        .normalize()
                        .toString()
                        .toLowerCase(Locale.ROOT));
    }

    @BeforeAll
    void verifyDisposableDatabase() {
        assertEquals(requiredEnvironmentValue(
                        "MEDICHANNEL_TEST_POSTGRES_DATABASE"),
                jdbcTemplate.queryForObject(
                        "SELECT current_database()", String.class));
        assertEquals(Integer.parseInt(requiredEnvironmentValue(
                        "MEDICHANNEL_TEST_POSTGRES_PORT")),
                jdbcTemplate.queryForObject(
                        "SELECT inet_server_port()", Integer.class));
        assertEquals(
                "127.0.0.1",
                jdbcTemplate.queryForObject(
                        "SELECT split_part(inet_server_addr()::text, '/', 1)",
                        String.class));
    }

    @BeforeEach
    void setUpMockMvcAndCleanSyntheticRows() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
        jdbcTemplate.update("DELETE FROM public.staff_activation_rate_limits");
        // V11 makes audit_logs append-only; the purge flag allows cleanup of this disposable database.
        jdbcTemplate.execute("DO $$ BEGIN PERFORM set_config('medichannel.audit_purge', 'on', true); "
                + "DELETE FROM public.audit_logs; END $$");
        jdbcTemplate.update(
                "DELETE FROM public.staff_activation_codes");
        jdbcTemplate.update("DELETE FROM public.users");
        dropTestTriggers();
    }

    @AfterEach
    void cleanTestTriggersAndRows() {
        dropTestTriggers();
    }

    @Test
    void flywayV1ThroughV6AndCompatibilityFixturesApply() {
        Integer successfulMigrations = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history "
                        + "WHERE success AND version IN ('1','2','3','4','5','6')",
                Integer.class);
        assertEquals(6, successfulMigrations);

        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.staff_activation_codes')",
                String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.staff_activation_codes_one_outstanding_per_user')",
                String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.staff_activation_codes_user_created')",
                String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.staff_activation_codes_expires_at')",
                String.class));
    }

    @Test
    void successfulActivationPersistsOnlyCommittedStateAndActivatesLogin() throws Exception {
        Fixture fixture = createFixture("success", "DOCTOR");

        MvcResult result = mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s",
                                  "activationCode":"%s",
                                  "password":"Permanent-Password1"
                                }
                                """.formatted(fixture.email(), fixture.activationCode())))
                .andExpect(status().isNoContent())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();

        assertFalse(result.getResponse().getContentAsString().contains("token"));
        assertEquals(0, result.getResponse().getCookies().length);
        assertNull(result.getRequest().getSession(false));

        User activated = userRepository.findById(fixture.userId()).orElseThrow();
        assertEquals(AccountStatus.ACTIVE, activated.getAccountStatus());
        assertNotEquals(fixture.placeholderPasswordHash(), activated.getPasswordHash());
        assertTrue(passwordEncoder.matches(
                "Permanent-Password1", activated.getPasswordHash()));
        assertFalse("Permanent-Password1".equals(activated.getPasswordHash()));

        StaffActivationCode consumed =
                activationCodeRepository.findById(fixture.codeId()).orElseThrow();
        assertNotNull(consumed.getConsumedAt());
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM public.audit_logs "
                        + "WHERE action='STAFF_ACCOUNT_ACTIVATED'",
                Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM public.audit_logs "
                        + "WHERE action='STAFF_ACCOUNT_ACTIVATED' "
                        + "AND user_id=? AND entity_type='USER' AND entity_id=?",
                Integer.class,
                fixture.userId(),
                fixture.userId()));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM public.audit_logs "
                        + "WHERE coalesce(action,'') LIKE '%' || ? || '%'",
                Integer.class,
                fixture.activationCode()));

        assertNoPersistedPlaintext(fixture.email());
        assertNoPersistedPlaintext(fixture.activationCode());
        assertNoPersistedPlaintext(fixture.displayName());

        var authenticated = authenticationService.authenticate(
                new com.medichannel.backend.dto.LoginRequest(
                        fixture.email(), "Permanent-Password1"));
        assertNotNull(authenticated);
        var claims = jwtService.validateToken(authenticated.token());
        assertEquals(Long.toString(fixture.userId()), claims.getSubject());
        assertEquals(fixture.role(), claims.getStringClaim("role"));
    }

    @Test
    void existingCustomerAuthenticationStillWorksAgainstPostgres() throws Exception {
        String email = "customer-" + System.nanoTime() + "@" + EMAIL_DOMAIN;
        String password = "Customer-Permanent1!";
        String normalizedEmail = email.toLowerCase(Locale.ROOT);

        User customer = new User();
        customer.setEmailCiphertext(emailEncryptionService.encrypt(normalizedEmail));
        customer.setEmailHmac(emailHmacService.computeEmailHmac(normalizedEmail));
        customer.setPasswordHash(passwordEncoder.encode(password));
        customer.setRole("CUSTOMER");
        customer.setAccountStatus(AccountStatus.ACTIVE);
        customer = userRepository.saveAndFlush(customer);

        var authenticated = authenticationService.authenticate(
                new com.medichannel.backend.dto.LoginRequest(email, password));
        var claims = jwtService.validateToken(authenticated.token());

        assertEquals(customer.getId().toString(), claims.getSubject());
        assertEquals("CUSTOMER", claims.getStringClaim("role"));
    }

    @Test
    void concurrentActivationAllowsOnlyOneSuccessAndOneAudit() throws Exception {
        Fixture fixture = createFixture("concurrent", "MANAGER");

        Connection lockHolder = dataSource.getConnection();
        lockHolder.setAutoCommit(false);
        try (PreparedStatement lockUser = lockHolder.prepareStatement(
                "SELECT id FROM public.users WHERE id = ? FOR UPDATE")) {
            lockUser.setLong(1, fixture.userId());
            try (ResultSet resultSet = lockUser.executeQuery()) {
                assertTrue(resultSet.next());
            }
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < 2; index++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("concurrency start barrier timed out");
                    }
                    return mockMvc.perform(post("/api/v1/auth/activate-staff")
                                    .contentType(
                                            org.springframework.http.MediaType.APPLICATION_JSON)
                                    .content("""
                                            {
                                              "email":"%s",
                                              "activationCode":"%s",
                                              "password":"Permanent-Password1"
                                            }
                                            """.formatted(
                                            fixture.email(),
                                            fixture.activationCode())))
                            .andReturn();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            assertEquals(2, awaitUserRowLockWaiters());
            lockHolder.commit();

            int noContentCount = 0;
            int badRequestCount = 0;
            for (Future<MvcResult> future : futures) {
                MvcResult response = future.get(20, TimeUnit.SECONDS);
                if (response.getResponse().getStatus() == 204) {
                    noContentCount++;
                    assertFalse(response.getResponse().getCookies().length > 0);
                } else if (response.getResponse().getStatus() == 400) {
                    badRequestCount++;
                    jsonPath("$.error")
                            .value("Unable to activate staff account")
                            .match(response);
                }
            }

            assertEquals(1, noContentCount);
            assertEquals(1, badRequestCount);
            User activated = userRepository.findById(fixture.userId()).orElseThrow();
            assertEquals(AccountStatus.ACTIVE, activated.getAccountStatus());
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM public.users "
                            + "WHERE id = ? AND account_status = 'ACTIVE' AND active",
                    Integer.class,
                    fixture.userId()));
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM public.staff_activation_codes "
                            + "WHERE user_id = ?",
                    Integer.class,
                    fixture.userId()));
            assertNotNull(
                    activationCodeRepository.findById(fixture.codeId()).orElseThrow()
                            .getConsumedAt());
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM public.audit_logs "
                            + "WHERE action='STAFF_ACCOUNT_ACTIVATED'",
                    Integer.class));
        } finally {
            if (!lockHolder.getAutoCommit()) {
                lockHolder.rollback();
            }
            lockHolder.close();
            executor.shutdownNow();
        }
    }

    @Test
    void passwordUpdateFailureRollsBackTheCompleteActivation() {
        Fixture fixture = createFixture("rollback-password", "DOCTOR");
        createPasswordUpdateFailureTrigger();

        assertThrows(
                Exception.class,
                () -> staffActivationService.activate(
                        new ActivateStaffRequest(
                                fixture.email(),
                                fixture.activationCode(),
                                "Permanent-Password1")));

        assertRollbackState(fixture);
    }

    @Test
    void statusAndCodeConsumptionFailureRollsBackTheCompleteActivation() {
        Fixture fixture = createFixture("rollback-code", "MANAGER");
        createCodeConsumptionFailureTrigger();

        assertThrows(
                Exception.class,
                () -> staffActivationService.activate(
                        new ActivateStaffRequest(
                                fixture.email(),
                                fixture.activationCode(),
                                "Permanent-Password1")));

        assertRollbackState(fixture);
    }

    @Test
    void auditInsertionFailureRollsBackTheCompleteActivation() {
        Fixture fixture = createFixture("rollback-audit", "DOCTOR");
        createAuditInsertionFailureTrigger();

        assertThrows(
                Exception.class,
                () -> staffActivationService.activate(
                        new ActivateStaffRequest(
                                fixture.email(),
                                fixture.activationCode(),
                                "Permanent-Password1")));

        assertRollbackState(fixture);
    }

    @Test
    void unknownEmailAndPendingLoginRemainGenericAndRestricted() throws Exception {
        Fixture fixture = createFixture("pending-login", "DOCTOR");

        mockMvcNoStoreBadRequest(
                "unknown-" + System.nanoTime() + "@example.invalid",
                "wrong-code");

        assertThrows(
                org.springframework.security.authentication.BadCredentialsException.class,
                () -> authenticationService.authenticate(
                        new com.medichannel.backend.dto.LoginRequest(
                                fixture.email(), "Permanent-Password1")));
    }

    @Test
    void requestTimeProjectionReadsCurrentStatusAndRoleFromPostgres() {
        Fixture fixture = createFixture("stage2f-current-account", "DOCTOR");
        User user = userRepository.findById(fixture.userId()).orElseThrow();

        AuthenticatedUserView pending =
                userRepository.findAuthenticationViewById(fixture.userId()).orElseThrow();
        assertEquals(AccountStatus.PENDING_ACTIVATION, pending.accountStatus());
        assertEquals("DOCTOR", pending.role());

        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setRole("MANAGER");
        userRepository.saveAndFlush(user);

        AuthenticatedUserView changed =
                userRepository.findAuthenticationViewById(fixture.userId()).orElseThrow();
        assertEquals(AccountStatus.ACTIVE, changed.accountStatus());
        assertEquals("MANAGER", changed.role());

        user.setAccountStatus(AccountStatus.DEACTIVATED);
        userRepository.saveAndFlush(user);

        AuthenticatedUserView deactivated =
                userRepository.findAuthenticationViewById(fixture.userId()).orElseThrow();
        assertEquals(AccountStatus.DEACTIVATED, deactivated.accountStatus());
        assertEquals("MANAGER", deactivated.role());
        assertFalse(jdbcTemplate.queryForObject(
                "SELECT active FROM public.users WHERE id = ?",
                Boolean.class,
                fixture.userId()));
    }

    @Test
    void sameJwtIsRejectedAfterAccountIsDeactivatedInPostgres() throws Exception {
        Fixture fixture = createFixture("stage2f-http-status", "DOCTOR");
        assertEquals(1, jdbcTemplate.update(
                "UPDATE public.users SET account_status = 'ACTIVE' WHERE id = ?",
                fixture.userId()));
        String token = jwtService.generateToken(
                Long.toString(fixture.userId()), "DOCTOR");

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(Long.toString(fixture.userId())))
                .andExpect(jsonPath("$.role").value("DOCTOR"));

        assertEquals(1, jdbcTemplate.update(
                "UPDATE public.users SET account_status = 'DEACTIVATED' WHERE id = ?",
                fixture.userId()));

        MvcResult rejected = mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(content().string(""))
                .andReturn();
        assertNull(rejected.getHandler());
    }

    @Test
    void sameJwtIsRejectedAfterDatabaseRoleChanges() throws Exception {
        Fixture fixture = createFixture("stage2f-http-role", "DOCTOR");
        assertEquals(1, jdbcTemplate.update(
                "UPDATE public.users SET account_status = 'ACTIVE' WHERE id = ?",
                fixture.userId()));
        String token = jwtService.generateToken(
                Long.toString(fixture.userId()), "DOCTOR");

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(Long.toString(fixture.userId())))
                .andExpect(jsonPath("$.role").value("DOCTOR"));

        assertEquals(1, jdbcTemplate.update(
                "UPDATE public.users SET role = 'MANAGER' WHERE id = ?",
                fixture.userId()));

        MvcResult rejected = mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(content().string(""))
                .andReturn();
        assertNull(rejected.getHandler());
    }

    private void mockMvcNoStoreBadRequest(String email, String activationCode)
            throws Exception {
        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s",
                                  "activationCode":"%s",
                                  "password":"Permanent-Password1"
                                }
                                """.formatted(email, activationCode)))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")));
    }

    private Fixture createFixture(String suffix, String role) {
        String email = "d24-" + suffix + "@" + EMAIL_DOMAIN;
        String normalizedEmail = email.toLowerCase();
        String activationCode =
                "D24-" + suffix + "-synthetic-activation-code";
        String emailCiphertext =
                emailEncryptionService.encrypt(normalizedEmail);
        String emailHmac =
                emailHmacService.computeEmailHmac(normalizedEmail);
        String displayName = "Synthetic Staff " + suffix;
        String placeholderPasswordHash =
                passwordEncoder.encode("Placeholder-Password1!");

        User user = new User();
        user.setEmailCiphertext(emailCiphertext);
        user.setEmailHmac(emailHmac);
        user.setPasswordHash(placeholderPasswordHash);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.PENDING_ACTIVATION);
        user = userRepository.saveAndFlush(user);

        long userId = user.getId();
        jdbcTemplate.update(
                "UPDATE public.users SET display_name_ciphertext = ? WHERE id = ?",
                displayNameEncryptionService.encrypt(
                        userId, "Synthetic " + suffix),
                userId);

        byte[] digest =
                activationCodeHmacService.computeForActiveKey(activationCode).digest();
        short keyVersion =
                activationCodeHmacService.computeForActiveKey(activationCode).keyVersion();
        StaffActivationCode code = new StaffActivationCode();
        code.setUserId(userId);
        code.setIssuedByUserId(userId);
        code.setCodeHmac(digest);
        code.setKeyVersion(keyVersion);
        OffsetDateTime now = OffsetDateTime.now();
        code.setCreatedAt(now.minusMinutes(1));
        code.setExpiresAt(now.plusHours(24));
        code = activationCodeRepository.saveAndFlush(code);

        return new Fixture(
                userId,
                code.getId(),
                email,
                activationCode,
                displayName,
                placeholderPasswordHash,
                role);
    }

    private void assertRollbackState(Fixture fixture) {
        User user = userRepository.findById(fixture.userId()).orElseThrow();
        assertEquals(AccountStatus.PENDING_ACTIVATION, user.getAccountStatus());
        assertEquals(fixture.placeholderPasswordHash(), user.getPasswordHash());
        assertFalse(jdbcTemplate.queryForObject(
                "SELECT active FROM public.users WHERE id = ?",
                Boolean.class,
                fixture.userId()));

        StaffActivationCode code =
                activationCodeRepository.findById(fixture.codeId()).orElseThrow();
        assertNull(code.getConsumedAt());
        assertNull(code.getRevokedAt());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM public.audit_logs "
                        + "WHERE action='STAFF_ACCOUNT_ACTIVATED' "
                        + "AND user_id=?",
                Integer.class,
                fixture.userId()));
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

    private void assertNoPersistedPlaintext(String value) {
        assertEquals(0, jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM (
                    SELECT to_jsonb(u)::text AS persisted_value FROM public.users u
                    UNION ALL
                    SELECT to_jsonb(c)::text FROM public.staff_activation_codes c
                    UNION ALL
                    SELECT to_jsonb(a)::text FROM public.audit_logs a
                ) persisted
                WHERE position(? IN persisted_value) > 0
                """,
                Integer.class,
                value));
    }

    private void createPasswordUpdateFailureTrigger() {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION public.test_fail_password_update()
                RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.password_hash IS DISTINCT FROM OLD.password_hash THEN
                        RAISE EXCEPTION 'test password update failure';
                    END IF;
                    RETURN NEW;
                END;
                $$;
                CREATE TRIGGER test_fail_password_update_trigger
                BEFORE UPDATE ON public.users
                FOR EACH ROW
                EXECUTE FUNCTION public.test_fail_password_update();
                """);
    }

    private void createCodeConsumptionFailureTrigger() {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION public.test_fail_code_consumption()
                RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.consumed_at IS NOT NULL
                       AND OLD.consumed_at IS NULL THEN
                        RAISE EXCEPTION 'test code consumption failure';
                    END IF;
                    RETURN NEW;
                END;
                $$;
                CREATE TRIGGER test_fail_code_consumption_trigger
                BEFORE UPDATE ON public.staff_activation_codes
                FOR EACH ROW
                EXECUTE FUNCTION public.test_fail_code_consumption();
                """);
    }

    private void createAuditInsertionFailureTrigger() {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION public.test_fail_activation_audit()
                RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.action = 'STAFF_ACCOUNT_ACTIVATED' THEN
                        RAISE EXCEPTION 'test audit insertion failure';
                    END IF;
                    RETURN NEW;
                END;
                $$;
                CREATE TRIGGER test_fail_activation_audit_trigger
                BEFORE INSERT ON public.audit_logs
                FOR EACH ROW
                EXECUTE FUNCTION public.test_fail_activation_audit();
                """);
    }

    private void dropTestTriggers() {
        jdbcTemplate.execute(
                "DROP TRIGGER IF EXISTS test_fail_password_update_trigger "
                        + "ON public.users");
        jdbcTemplate.execute(
                "DROP TRIGGER IF EXISTS test_fail_code_consumption_trigger "
                        + "ON public.staff_activation_codes");
        jdbcTemplate.execute(
                "DROP TRIGGER IF EXISTS test_fail_activation_audit_trigger "
                        + "ON public.audit_logs");
        jdbcTemplate.execute(
                "DROP FUNCTION IF EXISTS public.test_fail_password_update()");
        jdbcTemplate.execute(
                "DROP FUNCTION IF EXISTS public.test_fail_code_consumption()");
        jdbcTemplate.execute(
                "DROP FUNCTION IF EXISTS public.test_fail_activation_audit()");
    }

    private record Fixture(
            long userId,
            long codeId,
            String email,
            String activationCode,
            String displayName,
            String placeholderPasswordHash,
            String role) {
    }

    private static void verifyDisposableDatabaseBeforeSpringStarts() {
        String databaseName = requiredEnvironmentValue(
                "MEDICHANNEL_TEST_POSTGRES_DATABASE");
        String portValue = requiredEnvironmentValue(
                "MEDICHANNEL_TEST_POSTGRES_PORT");
        String url = requiredEnvironmentValue("MEDICHANNEL_TEST_POSTGRES_URL");
        String username = requiredEnvironmentValue(
                "MEDICHANNEL_TEST_POSTGRES_USERNAME");
        String expectedDirectory = requiredEnvironmentValue(
                "MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY");
        int port = Integer.parseInt(portValue);
        Path clusterRoot = Path.of(requiredEnvironmentValue(
                "MEDICHANNEL_TEST_POSTGRES_CLUSTER_ROOT"))
                .toAbsolutePath()
                .normalize();
        Path dataDirectory = Path.of(expectedDirectory)
                .toAbsolutePath()
                .normalize();
        boolean validDataDirectory = clusterRoot.getFileName().toString()
                .startsWith("medichannel-stage2d-postgres-")
                && dataDirectory.equals(
                        clusterRoot.resolve("data").toAbsolutePath().normalize())
                && "data".equalsIgnoreCase(
                        dataDirectory.getFileName().toString());

        if (!databaseName.startsWith("medichannel_stage2d_")
                || !url.equals("jdbc:postgresql://127.0.0.1:"
                        + port + "/" + databaseName)
                || !validDataDirectory) {
            throw new IllegalStateException(
                    "Disposable PostgreSQL test identity is invalid");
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
                    || !dataDirectory.toString().equalsIgnoreCase(
                            Path.of(identity.getString(4))
                                    .toAbsolutePath()
                                    .normalize()
                                    .toString())
                    || identity.getInt(5) != 18) {
                throw new IllegalStateException(
                        "PostgreSQL connection identity does not match the disposable cluster");
            }
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(
                    "Unable to verify the disposable PostgreSQL test database",
                    exception);
        }

        try (Connection connection = DriverManager.getConnection(url, username, "");
                Statement statement = connection.createStatement();
                ResultSet migrations = statement.executeQuery(
                        "SELECT COUNT(*) FROM public.flyway_schema_history "
                                + "WHERE success AND version IN ('1','2','3','4','5','6')")) {
            if (!migrations.next() || migrations.getInt(1) != 6) {
                throw new IllegalStateException(
                        "The disposable database must be migrated by the test bootstrap first");
            }
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(
                    "Disposable PostgreSQL migration history is not verified",
                    exception);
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
}
