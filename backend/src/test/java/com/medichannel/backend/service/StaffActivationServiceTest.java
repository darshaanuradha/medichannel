package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.ActivateStaffRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.StaffActivationCode;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.StaffActivationCodeRepository;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

class StaffActivationServiceTest {

    private static final long STAFF_ID = 87L;
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final String EMAIL = "doctor@example.invalid";
    private static final String EMAIL_HMAC = "synthetic-email-hmac";
    private static final String CODE = "syntheticActivationCode";
    private static final String PASSWORD = "Permanent-Password1";
    private static final byte[] DIGEST = new byte[32];

    private UserRepository userRepository;
    private StaffActivationCodeRepository activationCodeRepository;
    private AuditLogRepository auditLogRepository;
    private StaffAccountCreationAuditWriter auditWriter;
    private ActivationCodeHmacService activationCodeHmacService;
    private EmailHmacService emailHmacService;
    private PasswordEncoder passwordEncoder;
    private StaffActivationService service;

    @BeforeEach
    void setUp() {
        userRepository = org.mockito.Mockito.mock(UserRepository.class);
        activationCodeRepository =
                org.mockito.Mockito.mock(StaffActivationCodeRepository.class);
        auditLogRepository = org.mockito.Mockito.mock(AuditLogRepository.class);
        auditWriter = new StaffAccountCreationAuditWriter(auditLogRepository);
        activationCodeHmacService =
                org.mockito.Mockito.mock(ActivationCodeHmacService.class);
        emailHmacService = org.mockito.Mockito.mock(EmailHmacService.class);
        passwordEncoder = org.mockito.Mockito.mock(PasswordEncoder.class);

        when(emailHmacService.computeEmailHmac(EMAIL)).thenReturn(EMAIL_HMAC);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("bcrypt-permanent-password");

        service = new StaffActivationService(
                userRepository,
                activationCodeRepository,
                auditWriter,
                activationCodeHmacService,
                emailHmacService,
                passwordEncoder,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void activatesDoctorAndAuditsWithStaffAsActorAndTarget() {
        User user = pendingUser("DOCTOR");
        StaffActivationCode code = outstandingCode();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));
        when(activationCodeHmacService.verify((short) 3, CODE, DIGEST))
                .thenReturn(true);

        service.activate(request());

        verify(userRepository).findByEmailHmacForUpdate(EMAIL_HMAC);
        verify(activationCodeRepository).findOutstandingForUpdateByUserId(STAFF_ID);
        verify(activationCodeHmacService).verify((short) 3, CODE, DIGEST);
        assertEquals(AccountStatus.ACTIVE, user.getAccountStatus());
        assertEquals("bcrypt-permanent-password", user.getPasswordHash());
        assertNotEquals(PASSWORD, user.getPasswordHash());
        assertEquals(
                OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC),
                code.getConsumedAt());
        verify(userRepository).saveAndFlush(user);
        verify(activationCodeRepository).saveAndFlush(code);

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        AuditLog audit = auditCaptor.getValue();
        assertEquals(STAFF_ID, audit.getUserId());
        assertEquals(STAFF_ID, audit.getEntityId());
        assertEquals("USER", audit.getEntityType());
        assertEquals("STAFF_ACCOUNT_ACTIVATED", audit.getAction());
    }

    @Test
    void verifiesCodeWithPersistedKeyVersion() {
        User user = pendingUser("MANAGER");
        StaffActivationCode code = outstandingCode();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));
        when(activationCodeHmacService.verify((short) 3, CODE, DIGEST))
                .thenReturn(true);

        service.activate(request());

        verify(activationCodeHmacService).verify(code.getKeyVersion(), CODE, DIGEST);
    }

    @Test
    void unknownEmailIsRejectedAndLocksNothingElse() {
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.empty());

        assertThrows(
                StaffActivationService.InvalidStaffActivationException.class,
                () -> service.activate(request()));

        verify(activationCodeRepository, never()).findOutstandingForUpdateByUserId(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void invalidCodeExpiredConsumedRevokedAndIneligibleAreGenericFailures() {
        assertRejected(outstandingCodeWithDigestMismatch());
        assertRejected(outstandingCodeExpired());
        assertRejected(outstandingCodeConsumed());
        assertRejected(outstandingCodeRevoked());
        assertRejected(pendingUser("CUSTOMER"), outstandingCode());
        assertRejected(pendingUser("ADMIN"), outstandingCode());
        assertRejected(activeUser(), outstandingCode());
    }

    @Test
    void invalidPasswordDoesNotWriteOrAudit() {
        User user = pendingUser("DOCTOR");
        StaffActivationCode code = outstandingCode();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));

        assertThrows(
                com.medichannel.backend.exception.PasswordComplexityException.class,
                () -> service.activate(
                        new ActivateStaffRequest(EMAIL, CODE, "weak")));

        verify(activationCodeHmacService, never()).verify(anyShort(), any(), any());
        verify(passwordEncoder, never()).encode(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void auditFailurePropagatesAfterStateMutationAndMethodIsTransactional() throws Exception {
        User user = pendingUser("DOCTOR");
        StaffActivationCode code = outstandingCode();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));
        when(activationCodeHmacService.verify((short) 3, CODE, DIGEST))
                .thenReturn(true);
        when(auditLogRepository.saveAndFlush(any(AuditLog.class)))
                .thenThrow(new IllegalStateException("synthetic audit failure"));

        assertThrows(
                IllegalStateException.class,
                () -> service.activate(request()));

        assertTrue(StaffActivationService.class
                .getMethod("activate", ActivateStaffRequest.class)
                .isAnnotationPresent(Transactional.class));
    }

    @Test
    void passwordUpdateFailurePropagatesWithoutAudit() {
        User user = pendingUser("DOCTOR");
        StaffActivationCode code = outstandingCode();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));
        when(activationCodeHmacService.verify((short) 3, CODE, DIGEST))
                .thenReturn(true);
        when(userRepository.saveAndFlush(user))
                .thenThrow(new IllegalStateException("synthetic password update failure"));

        assertThrows(
                IllegalStateException.class,
                () -> service.activate(request()));

        verify(activationCodeRepository, never()).saveAndFlush(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void codeConsumptionFailurePropagatesBeforeAudit() {
        User user = pendingUser("MANAGER");
        StaffActivationCode code = outstandingCode();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));
        when(activationCodeHmacService.verify((short) 3, CODE, DIGEST))
                .thenReturn(true);
        when(activationCodeRepository.saveAndFlush(code))
                .thenThrow(new IllegalStateException("synthetic code update failure"));

        assertThrows(
                IllegalStateException.class,
                () -> service.activate(request()));

        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void deactivatedAccountIsRejected() {
        User user = pendingUser("DOCTOR");
        user.setAccountStatus(AccountStatus.DEACTIVATED);
        assertRejected(user, outstandingCode());
    }

    @Test
    void unknownPersistedKeyVersionIsAGenericActivationFailure() {
        User user = pendingUser("DOCTOR");
        StaffActivationCode code = outstandingCode();
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));
        when(activationCodeHmacService.verify((short) 3, CODE, DIGEST))
                .thenThrow(new IllegalArgumentException("unsupported key"));

        assertThrows(
                StaffActivationService.InvalidStaffActivationException.class,
                () -> service.activate(request()));

        verify(passwordEncoder, never()).encode(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    private void assertRejected(StaffActivationCode code) {
        assertRejected(pendingUser("DOCTOR"), code);
    }

    private void assertRejected(User user, StaffActivationCode code) {
        when(userRepository.findByEmailHmacForUpdate(EMAIL_HMAC))
                .thenReturn(Optional.of(user));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(code));
        when(activationCodeHmacService.verify((short) 3, CODE, DIGEST))
                .thenReturn(false);

        assertThrows(
                StaffActivationService.InvalidStaffActivationException.class,
                () -> service.activate(request()));
    }

    private StaffActivationCode outstandingCode() {
        StaffActivationCode code = new StaffActivationCode();
        code.setUserId(STAFF_ID);
        code.setKeyVersion((short) 3);
        code.setCodeHmac(DIGEST);
        code.setCreatedAt(
                OffsetDateTime.ofInstant(NOW.minusSeconds(3600), ZoneOffset.UTC));
        code.setExpiresAt(
                OffsetDateTime.ofInstant(NOW.plusSeconds(86400), ZoneOffset.UTC));
        return code;
    }

    private StaffActivationCode outstandingCodeWithDigestMismatch() {
        return outstandingCode();
    }

    private StaffActivationCode outstandingCodeExpired() {
        StaffActivationCode code = outstandingCode();
        code.setExpiresAt(
                OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        return code;
    }

    private StaffActivationCode outstandingCodeConsumed() {
        StaffActivationCode code = outstandingCode();
        code.setConsumedAt(
                OffsetDateTime.ofInstant(NOW.minusSeconds(60), ZoneOffset.UTC));
        return code;
    }

    private StaffActivationCode outstandingCodeRevoked() {
        StaffActivationCode code = outstandingCode();
        code.setRevokedAt(
                OffsetDateTime.ofInstant(NOW.minusSeconds(60), ZoneOffset.UTC));
        return code;
    }

    private User pendingUser(String role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", STAFF_ID);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.PENDING_ACTIVATION);
        user.setPasswordHash("placeholder-password-hash");
        return user;
    }

    private User activeUser() {
        User user = pendingUser("DOCTOR");
        user.setAccountStatus(AccountStatus.ACTIVE);
        return user;
    }

    private ActivateStaffRequest request() {
        return new ActivateStaffRequest(EMAIL, CODE, PASSWORD);
    }
}
