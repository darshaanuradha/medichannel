package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import jakarta.persistence.LockModeType;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

class AuthenticationServiceTest {

    private static final String EMAIL = "synthetic.user@example.invalid";
    private static final String PASSWORD = "synthetic-password";
    private static final String EMAIL_HMAC = "synthetic-email-hmac";
    private static final String STORED_PASSWORD_HASH = "synthetic-bcrypt-hash";
    private static final String DUMMY_PASSWORD_HASH = "synthetic-dummy-bcrypt-hash";
    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";
    private static final Instant NOW = Instant.parse("2026-11-28T00:00:00Z");
    private static final OffsetDateTime NOW_OFFSET = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC);

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private EmailHmacService emailHmacService;
    private JwtService jwtService;
    private AuthenticationService authenticationService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        emailHmacService = mock(EmailHmacService.class);
        jwtService = mock(JwtService.class);
        when(passwordEncoder.encode(any(CharSequence.class))).thenReturn(DUMMY_PASSWORD_HASH);
        when(emailHmacService.computeEmailHmac(EMAIL)).thenReturn(EMAIL_HMAC);
        authenticationService = new AuthenticationService(
                userRepository,
                passwordEncoder,
                emailHmacService,
                jwtService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"})
    void authenticatesCanonicalRoleAndReturnsOnlyJwt(String role) {
        User user = user(AccountStatus.ACTIVE, false, role, 0, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);
        when(jwtService.generateToken("42", role)).thenReturn("synthetic.jwt");

        assertEquals(
                new AuthenticationResult("synthetic.jwt"),
                authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        verify(emailHmacService).computeEmailHmac(EMAIL);
        verify(userRepository).findByEmailHmacForUpdate(EMAIL_HMAC);
        verify(passwordEncoder).matches(PASSWORD, STORED_PASSWORD_HASH);
        verify(jwtService).generateToken("42", role);
        verify(passwordEncoder, never()).encode(PASSWORD);
        verify(user).setFailedLoginAttempts(0);
        verify(user).setLocked(false);
        verify(user).setLockedUntil(null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "patient", "doctor", "staff", "UNRECOGNIZED"})
    void rejectsLegacyAndUnknownRolesWithoutIssuingToken(String role) {
        User user = user(AccountStatus.ACTIVE, false, role, 0, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();
    }

    // AD-03: a temporary password never yields a session.
    @Test
    void validTemporaryPasswordRequiresChangeAndIssuesNoToken() {
        User user = user(AccountStatus.ACTIVE, false, "DOCTOR", 0, null);
        when(user.isMustChangePassword()).thenReturn(true);
        when(user.getTemporaryPasswordExpiresAt()).thenReturn(NOW_OFFSET.plusHours(1));
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertThrows(StaffPasswordService.PasswordChangeRequiredException.class,
                () -> authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));
        verify(jwtService, never()).generateToken(any(), any());
    }

    @Test
    void loginSuccessAndFailureRecordAuditLogsWithIpAddress() {
        com.medichannel.backend.repository.AuditLogRepository auditRepo =
                mock(com.medichannel.backend.repository.AuditLogRepository.class);
        AuthenticationService auditedAuth = new AuthenticationService(
                userRepository,
                passwordEncoder,
                emailHmacService,
                jwtService,
                auditRepo,
                Clock.fixed(NOW, ZoneOffset.UTC));

        org.springframework.mock.web.MockHttpServletRequest httpRequest =
                new org.springframework.mock.web.MockHttpServletRequest();
        httpRequest.setRemoteAddr("198.51.100.24");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(httpRequest));
        try {
            User user = user(AccountStatus.ACTIVE, false, "CUSTOMER", 0, null);
            when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
            when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true, false);
            when(jwtService.generateToken("42", "CUSTOMER")).thenReturn("synthetic.jwt");

            auditedAuth.authenticate(new LoginRequest(EMAIL, PASSWORD));
            assertThrows(BadCredentialsException.class,
                    () -> auditedAuth.authenticate(new LoginRequest(EMAIL, PASSWORD)));

            org.mockito.ArgumentCaptor<com.medichannel.backend.entity.AuditLog> captor =
                    org.mockito.ArgumentCaptor.forClass(com.medichannel.backend.entity.AuditLog.class);
            verify(auditRepo, org.mockito.Mockito.times(2)).saveAndFlush(captor.capture());

            assertEquals("LOGIN_SUCCEEDED", captor.getAllValues().get(0).getAction());
            assertEquals("198.51.100.24", captor.getAllValues().get(0).getIpAddress().getHostAddress());
            assertEquals("LOGIN_FAILED", captor.getAllValues().get(1).getAction());
            assertEquals("198.51.100.24", captor.getAllValues().get(1).getIpAddress().getHostAddress());
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void expiredTemporaryPasswordIsRejectedAsInvalidCredentials() {
        User user = user(AccountStatus.ACTIVE, false, "DOCTOR", 0, null);
        when(user.isMustChangePassword()).thenReturn(true);
        when(user.getTemporaryPasswordExpiresAt()).thenReturn(NOW_OFFSET);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();
        verify(jwtService, never()).generateToken(any(), any());
    }

    @Test
    void wrongPasswordOnPendingChangeStillCountsAsFailedAttempt() {
        User user = user(AccountStatus.ACTIVE, false, "DOCTOR", 0, null);
        when(user.isMustChangePassword()).thenReturn(true);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();
        verify(user).setFailedLoginAttempts(1);
    }

    @Test
    void rejectsUnknownAccountUsingGenericErrorAndDummyHashCheck() {
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.empty());
        when(passwordEncoder.matches(PASSWORD, DUMMY_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();

        verify(passwordEncoder).matches(PASSWORD, DUMMY_PASSWORD_HASH);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void rejectsIncorrectPasswordUsingGenericError() {
        User user = user(AccountStatus.ACTIVE, false, "CUSTOMER", 0, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();
        verify(user).setFailedLoginAttempts(1);
    }

    @Test
    void rejectsPendingAccountWithoutIncrementingAttempts() {
        User user = user(AccountStatus.PENDING_ACTIVATION, false, "CUSTOMER", 2, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();

        verify(user, never()).setFailedLoginAttempts(anyInt());
        verify(user, never()).setLocked(anyBoolean());
        verify(user, never()).setLockedUntil(any());
    }

    @Test
    void rejectsDeactivatedAccountWithoutIncrementingAttempts() {
        User user = user(AccountStatus.DEACTIVATED, false, "CUSTOMER", 2, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();

        verify(user, never()).setFailedLoginAttempts(anyInt());
        verify(user, never()).setLocked(anyBoolean());
        verify(user, never()).setLockedUntil(any());
    }

    @Test
    void rejectsLockedAccountUsingGenericError() {
        User user = user(AccountStatus.ACTIVE, true, "CUSTOMER", 5, NOW_OFFSET.plusMinutes(1));
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();

        verify(user, never()).setFailedLoginAttempts(anyInt());
        verify(user, never()).setLocked(anyBoolean());
        verify(user, never()).setLockedUntil(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void incrementsFailedAttemptsOnceForFailuresOneThroughFour(int previousAttempts) {
        User user = user(AccountStatus.ACTIVE, false, "CUSTOMER", previousAttempts, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();

        verify(user).setFailedLoginAttempts(previousAttempts + 1);
        verify(user, never()).setLocked(true);
        verify(user, never()).setLockedUntil(any());
    }

    @Test
    void fifthFailureLocksAccountForFifteenMinutes() {
        User user = user(AccountStatus.ACTIVE, false, "CUSTOMER", 4, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();

        verify(user).setFailedLoginAttempts(5);
        verify(user).setLocked(true);
        verify(user).setLockedUntil(NOW_OFFSET.plusMinutes(15));
    }

    @Test
    void lockExpiresAtExactBoundaryAndSuccessfulLoginResetsState() {
        User user = user(AccountStatus.ACTIVE, true, "CUSTOMER", 5, NOW_OFFSET);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);
        when(jwtService.generateToken("42", "CUSTOMER")).thenReturn("synthetic.jwt");

        assertEquals(
                new AuthenticationResult("synthetic.jwt"),
                authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        verify(user).setFailedLoginAttempts(0);
        verify(user).setLocked(false);
        verify(user).setLockedUntil(null);
        verify(jwtService).generateToken("42", "CUSTOMER");
    }

    @Test
    void expiredLockWithWrongPasswordResetsThenCountsNewFailure() {
        User user = user(
                AccountStatus.ACTIVE, true, "CUSTOMER", 5, NOW_OFFSET.minusSeconds(1));
        doReturn(0).when(user).getFailedLoginAttempts();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();

        var inOrder = inOrder(user);
        inOrder.verify(user).setFailedLoginAttempts(0);
        inOrder.verify(user).setLocked(false);
        inOrder.verify(user).setLockedUntil(null);
        inOrder.verify(user).setFailedLoginAttempts(1);
    }

    @Test
    void successfulPasswordResetsPriorFailuresAndClearsLockFields() {
        User user = user(AccountStatus.ACTIVE, false, "CUSTOMER", 3, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);
        when(jwtService.generateToken("42", "CUSTOMER")).thenReturn("synthetic.jwt");

        assertNotNull(authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        verify(user).setFailedLoginAttempts(0);
        verify(user).setLocked(false);
        verify(user).setLockedUntil(null);
    }

    @Test
    void unknownAccountUsesDummyHashAndDoesNotModifyRecords() {
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.empty());
        when(passwordEncoder.matches(PASSWORD, DUMMY_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();

        verify(passwordEncoder).matches(PASSWORD, DUMMY_PASSWORD_HASH);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void legacyLockedAccountWithoutExpiryRemainsLocked() {
        User user = user(AccountStatus.ACTIVE, true, "CUSTOMER", 2, null);
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();

        verify(user, never()).setFailedLoginAttempts(anyInt());
        verify(user, never()).setLocked(false);
        verify(user, never()).setLockedUntil(any());
    }

    @Test
    void accountLookupUsesPessimisticLockInsideWriteTransaction() throws Exception {
        Lock lock = UserRepository.class
                .getMethod("findByEmailHmacForUpdate", String.class)
                .getAnnotation(Lock.class);
        Transactional transaction = AuthenticationService.class
                .getMethod("authenticate", LoginRequest.class)
                .getAnnotation(Transactional.class);

        assertNotNull(lock);
        assertEquals(LockModeType.PESSIMISTIC_WRITE, lock.value());
        assertNotNull(transaction);
        assertFalse(transaction.readOnly());
        assertEquals(BadCredentialsException.class, transaction.noRollbackFor()[0]);
    }

    @Test
    void springUsesTheRequiredProductionConstructor() throws Exception {
        var productionConstructor = AuthenticationService.class.getConstructor(
                UserRepository.class,
                PasswordEncoder.class,
                EmailHmacService.class,
                JwtService.class,
                org.springframework.beans.factory.ObjectProvider.class);

        assertNotNull(productionConstructor.getAnnotation(Autowired.class));
        assertThrows(
                NoSuchMethodException.class,
                () -> AuthenticationService.class.getConstructor());
    }

    @Test
    void validatesEmailAndPasswordFields() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Set<String> invalidProperties = factory.getValidator()
                    .validate(new LoginRequest("not-an-email", ""))
                    .stream()
                    .map(violation -> violation.getPropertyPath().toString())
                    .collect(Collectors.toSet());

            assertEquals(Set.of("email", "password"), invalidProperties);
            assertEquals(
                    0,
                    factory.getValidator()
                            .validate(new LoginRequest(
                                    "  synthetic.user@example.invalid  ", PASSWORD))
                            .size());
        }
    }

    @Test
    void loginDoesNotRequirePasswordComplexityOrModifyPassword() {
        String existingPassword = "  old password  ";
        LoginRequest request = new LoginRequest("synthetic.user@example.invalid", existingPassword);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertEquals(0, factory.getValidator().validate(request).size());
        }
        assertEquals(existingPassword, request.password());
    }

    private User user(
            AccountStatus accountStatus,
            boolean locked,
            String role,
            int failedAttempts,
            OffsetDateTime lockedUntil) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(42L);
        when(user.getPasswordHash()).thenReturn(STORED_PASSWORD_HASH);
        when(user.getAccountStatus()).thenReturn(accountStatus);
        when(user.isLocked()).thenReturn(locked);
        when(user.getRole()).thenReturn(role);
        when(user.getFailedLoginAttempts()).thenReturn(failedAttempts);
        when(user.getLockedUntil()).thenReturn(lockedUntil);
        return user;
    }

    private void assertInvalidCredentials() {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(INVALID_CREDENTIALS_MESSAGE, exception.getMessage());
        verify(jwtService, never()).generateToken(any(String.class), any(String.class));
    }
}
