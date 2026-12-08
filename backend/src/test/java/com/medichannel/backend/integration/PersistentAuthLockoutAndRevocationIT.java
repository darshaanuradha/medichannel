package com.medichannel.backend.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.medichannel.backend.BackendApplication;
import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.security.JwtAuthenticationFilter;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.EmailHmacService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.UserCreationService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Tag("postgres-integration")
@EnabledIfEnvironmentVariable(named = "MEDICHANNEL_PG_IT_URL", matches = "^jdbc:postgresql://.+")
class PersistentAuthLockoutAndRevocationIT {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final String VALID_PASSWORD = "Synthetic-Password1";
    private static final String WRONG_PASSWORD = "Wrong-Password9";

    private static final KeyPair EPHEMERAL_RSA = generateRsaKeyPair();
    private static final String EPHEMERAL_AES_KEY =
            Base64.getEncoder().encodeToString("ct11-disposable-aes-key-32-bytes".getBytes());
    private static final String EPHEMERAL_HMAC_KEY =
            "ct11-disposable-hmac-key-material-32-bytes";
    private static final String PRIVATE_PEM = toPem(
            "PRIVATE KEY", EPHEMERAL_RSA.getPrivate().getEncoded());
    private static final String PUBLIC_PEM = toPem(
            "PUBLIC KEY", EPHEMERAL_RSA.getPublic().getEncoded());

    @DynamicPropertySource
    static void configureDisposablePostgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("MEDICHANNEL_PG_IT_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("MEDICHANNEL_PG_IT_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("MEDICHANNEL_PG_IT_PASSWORD"));
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("medichannel.security.email-encryption.key", () -> EPHEMERAL_AES_KEY);
        registry.add("medichannel.security.email-hmac.key", () -> EPHEMERAL_HMAC_KEY);
        registry.add("medichannel.security.jwt.private-key-pem", () -> PRIVATE_PEM);
        registry.add("medichannel.security.jwt.public-key-pem", () -> PUBLIC_PEM);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserCreationService userCreationService;

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private RevokedTokenService revokedTokenService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EmailHmacService emailHmacService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void fiveFailuresPersistFifteenMinuteLockoutAndRejectValidPasswordWithGenericError()
            throws Exception {
        String email = uniqueEmail("lockout5");
        User created = userCreationService.createUser(email, VALID_PASSWORD, "CUSTOMER");

        for (int attempt = 1; attempt <= 4; attempt++) {
            String body = mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(APPLICATION_JSON)
                            .content(loginJson(email, WRONG_PASSWORD)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("Invalid email or password"))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertFalse(body.toLowerCase().contains("lock"));

            User reloaded = userRepository.findById(created.getId()).orElseThrow();
            assertEquals(attempt, reloaded.getFailedLoginAttempts());
            assertFalse(reloaded.isLocked());
            assertNull(reloaded.getLockedUntil());
        }

        // 5th failure locks account for 15 minutes
        Instant beforeFifth = Instant.now().minusSeconds(2);
        String fifthBody = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content(loginJson(email, WRONG_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(fifthBody.toLowerCase().contains("lock"));
        Instant afterFifth = Instant.now().plusSeconds(2);

        User lockedUser = userRepository.findById(created.getId()).orElseThrow();
        assertEquals(5, lockedUser.getFailedLoginAttempts());
        assertTrue(lockedUser.isLocked());
        assertNotNull(lockedUser.getLockedUntil());
        Instant lockedUntilInstant = lockedUser.getLockedUntil().toInstant();
        assertTrue(lockedUntilInstant.isAfter(beforeFifth.plusSeconds(14 * 60 + 55)));
        assertTrue(lockedUntilInstant.isBefore(afterFifth.plusSeconds(15 * 60 + 5)));

        // Valid password while locked is still rejected with the exact same generic error
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content(loginJson(email, VALID_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));

        User stillLocked = userRepository.findById(created.getId()).orElseThrow();
        assertEquals(5, stillLocked.getFailedLoginAttempts());
        assertTrue(stillLocked.isLocked());
    }

    @Test
    void exactFifteenMinuteBoundaryInUtcAndColomboPermitsResetInPostgreSql() throws Exception {
        String email = uniqueEmail("boundary");
        User created = userCreationService.createUser(email, VALID_PASSWORD, "CUSTOMER");

        // Lock via 5 real failures
        for (int i = 0; i < 5; i++) {
            assertThrows(
                    BadCredentialsException.class,
                    () -> authenticationService.authenticate(new LoginRequest(email, WRONG_PASSWORD)));
        }

        // Set locked_until to +3 seconds expressed in Asia/Colombo (+05:30) TIMESTAMPTZ
        OffsetDateTime futureColombo = OffsetDateTime.now(COLOMBO).plusSeconds(3);
        jdbcTemplate.update(
                "UPDATE public.users SET locked_until = ? WHERE id = ?",
                futureColombo,
                created.getId());

        assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(new LoginRequest(email, VALID_PASSWORD)));
        assertTrue(userRepository.findById(created.getId()).orElseThrow().isLocked());

        // Move locked_until to exact now (UTC instant stored via Asia/Colombo offset) -> lock expired
        OffsetDateTime exactExpiredColombo = OffsetDateTime.now(COLOMBO).minusNanos(1_000_000);
        jdbcTemplate.update(
                "UPDATE public.users SET locked_until = ? WHERE id = ?",
                exactExpiredColombo,
                created.getId());

        AuthenticationResult result =
                authenticationService.authenticate(new LoginRequest(email, VALID_PASSWORD));
        assertNotNull(result.token());

        User reset = userRepository.findById(created.getId()).orElseThrow();
        assertEquals(0, reset.getFailedLoginAttempts());
        assertFalse(reset.isLocked());
        assertNull(reset.getLockedUntil());

        // Expired lock + wrong password resets then counts new failure = 1
        jdbcTemplate.update(
                "UPDATE public.users SET failed_login_attempts = 5, locked = true, locked_until = ? WHERE id = ?",
                OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1),
                created.getId());

        assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(new LoginRequest(email, WRONG_PASSWORD)));

        User recounted = userRepository.findById(created.getId()).orElseThrow();
        assertEquals(1, recounted.getFailedLoginAttempts());
        assertFalse(recounted.isLocked());
        assertNull(recounted.getLockedUntil());
    }

    @Test
    void concurrentFailuresNeverExceedFiveAndConcurrentFailureSuccessRaceIsSerializedByForUpdate()
            throws Exception {
        // Part A: 10 concurrent wrong-password logins on a fresh customer
        String emailA = uniqueEmail("concurrent-fail");
        User userA = userCreationService.createUser(emailA, VALID_PASSWORD, "CUSTOMER");

        int threads = 10;
        ExecutorService poolA = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrierA = new CyclicBarrier(threads);
        AtomicInteger badCredentialCount = new AtomicInteger();
        List<Future<Void>> futuresA = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futuresA.add(poolA.submit(() -> {
                barrierA.await(10, TimeUnit.SECONDS);
                try {
                    authenticationService.authenticate(new LoginRequest(emailA, WRONG_PASSWORD));
                } catch (BadCredentialsException expected) {
                    badCredentialCount.incrementAndGet();
                }
                return null;
            }));
        }
        for (Future<Void> future : futuresA) {
            future.get(30, TimeUnit.SECONDS);
        }
        poolA.shutdownNow();

        assertEquals(threads, badCredentialCount.get());
        User persistedA = userRepository.findById(userA.getId()).orElseThrow();
        assertEquals(5, persistedA.getFailedLoginAttempts());
        assertTrue(persistedA.isLocked());
        assertNotNull(persistedA.getLockedUntil());

        // Part B: Race between 5th failure and valid login at 4 prior failures
        String emailB = uniqueEmail("concurrent-race");
        User userB = userCreationService.createUser(emailB, VALID_PASSWORD, "CUSTOMER");
        for (int i = 0; i < 4; i++) {
            assertThrows(
                    BadCredentialsException.class,
                    () -> authenticationService.authenticate(new LoginRequest(emailB, WRONG_PASSWORD)));
        }

        ExecutorService poolB = Executors.newFixedThreadPool(2);
        CyclicBarrier barrierB = new CyclicBarrier(2);
        Callable<Boolean> wrongTask = () -> {
            barrierB.await(10, TimeUnit.SECONDS);
            try {
                authenticationService.authenticate(new LoginRequest(emailB, WRONG_PASSWORD));
                return true;
            } catch (BadCredentialsException expected) {
                return false;
            }
        };
        Callable<Boolean> validTask = () -> {
            barrierB.await(10, TimeUnit.SECONDS);
            try {
                authenticationService.authenticate(new LoginRequest(emailB, VALID_PASSWORD));
                return true;
            } catch (BadCredentialsException expected) {
                return false;
            }
        };

        Future<Boolean> wrongOutcome = poolB.submit(wrongTask);
        Future<Boolean> validOutcome = poolB.submit(validTask);
        assertFalse(wrongOutcome.get(30, TimeUnit.SECONDS));
        boolean validSucceeded = validOutcome.get(30, TimeUnit.SECONDS);
        poolB.shutdownNow();

        User persistedB = userRepository.findById(userB.getId()).orElseThrow();
        if (validSucceeded) {
            // Valid ran first (reset to 0), then wrong ran (incremented to 1)
            assertEquals(1, persistedB.getFailedLoginAttempts());
            assertFalse(persistedB.isLocked());
            assertNull(persistedB.getLockedUntil());
        } else {
            // Wrong ran first (locked at 5), then valid was rejected
            assertEquals(5, persistedB.getFailedLoginAttempts());
            assertTrue(persistedB.isLocked());
            assertNotNull(persistedB.getLockedUntil());
        }
    }

    @Test
    void inactiveCustomerIsRejectedWithoutMutatingPersistedLockoutState() throws Exception {
        String email = uniqueEmail("inactive");
        User created = userCreationService.createUser(email, VALID_PASSWORD, "CUSTOMER");
        jdbcTemplate.update(
                "UPDATE public.users SET active = false, failed_login_attempts = 2 WHERE id = ?",
                created.getId());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content(loginJson(email, VALID_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content(loginJson(email, WRONG_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));

        User unchanged = userRepository.findById(created.getId()).orElseThrow();
        assertFalse(unchanged.isActive());
        assertEquals(2, unchanged.getFailedLoginAttempts());
        assertFalse(unchanged.isLocked());
        assertNull(unchanged.getLockedUntil());
    }

    @Test
    void logoutRevocationAndLockoutSurviveFullSpringRestartAndStoreOnlyJti() throws Exception {
        String email = uniqueEmail("restart-revoke");
        User created = userCreationService.createUser(email, VALID_PASSWORD, "CUSTOMER");

        // 1. Login and confirm token works on /api/v1/auth/me
        String loginResponse = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content(loginJson(email, VALID_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rawJwt = JsonPath.read(loginResponse, "$.token");
        String jti = jwtService.validateToken(rawJwt).getJWTID();
        Instant expiresAt = jwtService.validateToken(rawJwt).getExpirationTime().toInstant();

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + rawJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        // 2. Logout revokes token in PostgreSQL
        mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + rawJwt))
                .andExpect(status().isNoContent());

        // Concurrent/duplicate revocations are safe via ON CONFLICT DO NOTHING
        ExecutorService revokePool = Executors.newFixedThreadPool(4);
        CyclicBarrier revokeBarrier = new CyclicBarrier(4);
        List<Future<Void>> revokeFutures = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            revokeFutures.add(revokePool.submit(() -> {
                revokeBarrier.await(10, TimeUnit.SECONDS);
                revokedTokenService.revoke(jti, expiresAt);
                return null;
            }));
        }
        for (Future<Void> future : revokeFutures) {
            future.get(15, TimeUnit.SECONDS);
        }
        revokePool.shutdownNow();

        // Verify persisted row stores only JTI + timestamps and NEVER the raw JWT
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT jti, revoked_at, expires_at FROM public.revoked_tokens WHERE jti = ?",
                jti);
        assertEquals(1, rows.size());
        assertEquals(jti, rows.get(0).get("jti"));
        assertNotNull(rows.get(0).get("revoked_at"));
        assertNotNull(rows.get(0).get("expires_at"));
        assertFalse(rows.get(0).values().toString().contains(rawJwt));

        // 3. Revoked token is immediately rejected
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + rawJwt))
                .andExpect(status().isUnauthorized());

        // Also lock a second user so we verify lockout survives restart too
        String lockedEmail = uniqueEmail("restart-locked");
        userCreationService.createUser(lockedEmail, VALID_PASSWORD, "CUSTOMER");
        for (int i = 0; i < 5; i++) {
            assertThrows(
                    BadCredentialsException.class,
                    () -> authenticationService.authenticate(new LoginRequest(lockedEmail, WRONG_PASSWORD)));
        }

        // 4. Boot a brand-new Spring Boot ApplicationContext on an ephemeral port against the same PostgreSQL DB (simulates full process restart)
        try (ConfigurableApplicationContext restartedContext = new SpringApplicationBuilder(BackendApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(
                        "--server.port=0",
                        "--spring.datasource.url=" + System.getenv("MEDICHANNEL_PG_IT_URL"),
                        "--spring.datasource.username=" + System.getenv("MEDICHANNEL_PG_IT_USERNAME"),
                        "--spring.datasource.password=" + System.getenv("MEDICHANNEL_PG_IT_PASSWORD"),
                        "--spring.jpa.hibernate.ddl-auto=validate",
                        "--spring.flyway.enabled=true",
                        "--medichannel.security.email-encryption.key=" + EPHEMERAL_AES_KEY,
                        "--medichannel.security.email-hmac.key=" + EPHEMERAL_HMAC_KEY,
                        "--medichannel.security.jwt.private-key-pem=" + PRIVATE_PEM,
                        "--medichannel.security.jwt.public-key-pem=" + PUBLIC_PEM)) {

            RevokedTokenService restartedRevocation = restartedContext.getBean(RevokedTokenService.class);
            JwtService restartedJwtService = restartedContext.getBean(JwtService.class);
            AuthenticationService restartedAuth = restartedContext.getBean(AuthenticationService.class);
            UserRepository restartedUsers = restartedContext.getBean(UserRepository.class);

            // Revoked JTI is still blocked after restart
            assertTrue(restartedRevocation.isRevoked(jti));

            // Filter on restarted context blocks both the revoked JWT and an expired JWT
            JwtAuthenticationFilter restartedFilter =
                    new JwtAuthenticationFilter(restartedJwtService, restartedRevocation);

            MockHttpServletRequest revokedReq = new MockHttpServletRequest("GET", "/api/v1/auth/me");
            revokedReq.addHeader("Authorization", "Bearer " + rawJwt);
            MockHttpServletResponse revokedRes = new MockHttpServletResponse();
            restartedFilter.doFilter(revokedReq, revokedRes, new MockFilterChain());
            assertEquals(401, revokedRes.getStatus());

            String expiredJwt = buildExpiredJwt(created.getId().toString(), "CUSTOMER");
            MockHttpServletRequest expiredReq = new MockHttpServletRequest("GET", "/api/v1/auth/me");
            expiredReq.addHeader("Authorization", "Bearer " + expiredJwt);
            MockHttpServletResponse expiredRes = new MockHttpServletResponse();
            restartedFilter.doFilter(expiredReq, expiredRes, new MockFilterChain());
            assertEquals(401, expiredRes.getStatus());

            // Locked account remains locked across restart even with valid password
            assertThrows(
                    BadCredentialsException.class,
                    () -> restartedAuth.authenticate(new LoginRequest(lockedEmail, VALID_PASSWORD)));
            User persistedLocked = restartedUsers
                    .findByEmailHmac(emailHmacService.computeEmailHmac(lockedEmail))
                    .orElseThrow();
            assertTrue(persistedLocked.isLocked());
            assertEquals(5, persistedLocked.getFailedLoginAttempts());
        }
    }

    private static String uniqueEmail(String prefix) {
        return prefix + "." + UUID.randomUUID().toString().substring(0, 8) + "@example.invalid";
    }

    private static String loginJson(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private static String buildExpiredJwt(String subject, String role) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(subject)
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now.minusSeconds(3600)))
                .expirationTime(Date.from(now.minusSeconds(120)))
                .claim("role", role)
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) EPHEMERAL_RSA.getPrivate()));
        return jwt.serialize();
    }

    private static KeyPair generateRsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to generate ephemeral test RSA key pair", exception);
        }
    }

    private static String toPem(String type, byte[] derBytes) {
        String encoded = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(derBytes);
        return "-----BEGIN " + type + "-----\n" + encoded + "\n-----END " + type + "-----";
    }
}
