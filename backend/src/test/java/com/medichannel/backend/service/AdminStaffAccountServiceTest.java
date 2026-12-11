package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CreateStaffAccountRequest;
import com.medichannel.backend.dto.CreatedStaffAccountResponse;
import com.medichannel.backend.dto.ReissuedStaffActivationCodeResponse;
import com.medichannel.backend.dto.StaffAccountRole;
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
import java.util.Base64;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

class AdminStaffAccountServiceTest {

    private static final long ADMIN_ID = 42L;
    private static final long STAFF_ID = 87L;
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final String EMAIL = "doctor@example.invalid";
    private static final String EMAIL_HMAC = "synthetic-email-hmac";
    private static final String EMAIL_CIPHERTEXT = "synthetic-email-ciphertext";
    private static final String DISPLAY_NAME_CIPHERTEXT = "synthetic-name-ciphertext";
    private static final byte[] ACTIVATION_DIGEST = new byte[32];

    private UserRepository userRepository;
    private StaffActivationCodeRepository activationCodeRepository;
    private AuditLogRepository auditLogRepository;
    private StaffAccountCreationAuditWriter auditWriter;
    private PasswordEncoder passwordEncoder;
    private EmailEncryptionService emailEncryptionService;
    private EmailHmacService emailHmacService;
    private StaffDisplayNameEncryptionService displayNameEncryptionService;
    private ActivationCodeHmacService activationCodeHmacService;
    private RateLimitEnforcementService rateLimitEnforcementService;
    private AdminStaffAccountService service;

    @BeforeEach
    void setUp() {
        userRepository = org.mockito.Mockito.mock(UserRepository.class);
        activationCodeRepository =
                org.mockito.Mockito.mock(StaffActivationCodeRepository.class);
        auditLogRepository = org.mockito.Mockito.mock(AuditLogRepository.class);
        auditWriter = new StaffAccountCreationAuditWriter(auditLogRepository);
        PasswordEncoder bcryptPasswordEncoder = new BCryptPasswordEncoder(4);
        passwordEncoder = org.mockito.Mockito.mock(PasswordEncoder.class);
        when(passwordEncoder.encode(anyString()))
                .thenAnswer(invocation -> bcryptPasswordEncoder.encode(invocation.getArgument(0)));
        emailEncryptionService = org.mockito.Mockito.mock(EmailEncryptionService.class);
        emailHmacService = org.mockito.Mockito.mock(EmailHmacService.class);
        displayNameEncryptionService =
                org.mockito.Mockito.mock(StaffDisplayNameEncryptionService.class);
        activationCodeHmacService =
                org.mockito.Mockito.mock(ActivationCodeHmacService.class);
        rateLimitEnforcementService =
                org.mockito.Mockito.mock(RateLimitEnforcementService.class);

        when(emailHmacService.computeEmailHmac(EMAIL)).thenReturn(EMAIL_HMAC);
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.empty());
        when(emailEncryptionService.encrypt(EMAIL)).thenReturn(EMAIL_CIPHERTEXT);
        when(displayNameEncryptionService.encrypt(STAFF_ID, "Doctor Example"))
                .thenReturn(DISPLAY_NAME_CIPHERTEXT);
        when(activationCodeHmacService.computeForActiveKey(anyString()))
                .thenReturn(new VersionedDigest((short) 3, ACTIVATION_DIGEST));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", STAFF_ID);
            return user;
        });
        service = new AdminStaffAccountService(
                userRepository,
                activationCodeRepository,
                auditWriter,
                passwordEncoder,
                emailEncryptionService,
                emailHmacService,
                displayNameEncryptionService,
                activationCodeHmacService,
                rateLimitEnforcementService,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new java.security.SecureRandom());
    }

    @Test
    void createsDoctorPendingActivationWithRandomCodeAndEncryptedNameBoundToDatabaseId() {
        CreatedStaffAccountResponse response = service.create(
                request(StaffAccountRole.DOCTOR), ADMIN_ID);

        assertEquals(STAFF_ID, response.id());
        assertEquals("Doctor Example", response.displayName());
        assertEquals(EMAIL, response.email());
        assertEquals(StaffAccountRole.DOCTOR, response.role());
        assertEquals(AccountStatus.PENDING_ACTIVATION, response.accountStatus());
        assertTrue(response.activationCode().matches("[A-Za-z0-9_-]{43}"));
        assertEquals(32, Base64.getUrlDecoder().decode(response.activationCode()).length);
        assertEquals(OffsetDateTime.ofInstant(NOW.plusSeconds(86400), ZoneOffset.UTC),
                response.expiresAt());

        verify(displayNameEncryptionService).encrypt(STAFF_ID, "Doctor Example");
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, org.mockito.Mockito.times(2)).saveAndFlush(userCaptor.capture());
        User persistedUser = userCaptor.getAllValues().get(0);
        assertEquals(AccountStatus.PENDING_ACTIVATION, persistedUser.getAccountStatus());
        assertEquals("DOCTOR", persistedUser.getRole());
        assertEquals(EMAIL_CIPHERTEXT, persistedUser.getEmailCiphertext());
        assertEquals(DISPLAY_NAME_CIPHERTEXT, persistedUser.getDisplayNameCiphertext());
        verify(emailEncryptionService).encrypt(EMAIL);
        verify(emailHmacService).computeEmailHmac(EMAIL);
        assertNotEquals("Chosen-Staff-Password1", persistedUser.getPasswordHash());
        assertFalse(new BCryptPasswordEncoder(4).matches(
                "Chosen-Staff-Password1", persistedUser.getPasswordHash()));

        ArgumentCaptor<String> placeholderCaptor = ArgumentCaptor.forClass(String.class);
        verify(passwordEncoder).encode(placeholderCaptor.capture());
        assertEquals(
                32,
                Base64.getUrlDecoder().decode(placeholderCaptor.getValue()).length);
        assertNotEquals("Chosen-Staff-Password1", placeholderCaptor.getValue());
        assertTrue(new BCryptPasswordEncoder(4).matches(
                placeholderCaptor.getValue(), persistedUser.getPasswordHash()));
        verify(activationCodeHmacService).computeForActiveKey(response.activationCode());
    }

    @Test
    void createsManagerWithDistinctActivationCodeOnEachRequest() {
        CreatedStaffAccountResponse first =
                service.create(request(StaffAccountRole.MANAGER), ADMIN_ID);
        CreatedStaffAccountResponse second =
                service.create(request(StaffAccountRole.MANAGER), ADMIN_ID);

        assertEquals(StaffAccountRole.MANAGER, first.role());
        assertNotEquals(first.activationCode(), second.activationCode());
    }

    @Test
    void persistsOnlyActivationDigestAndVersionAndWritesActorTargetAudit() {
        CreatedStaffAccountResponse response =
                service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID);

        ArgumentCaptor<StaffActivationCode> activationCaptor =
                ArgumentCaptor.forClass(StaffActivationCode.class);
        verify(activationCodeRepository).saveAndFlush(activationCaptor.capture());
        StaffActivationCode persistedCode = activationCaptor.getValue();
        assertEquals(STAFF_ID, persistedCode.getUserId());
        assertEquals(ADMIN_ID, persistedCode.getIssuedByUserId());
        assertArrayEquals(ACTIVATION_DIGEST, persistedCode.getCodeHmac());
        assertEquals(3, persistedCode.getKeyVersion());
        assertEquals(response.expiresAt(), persistedCode.getExpiresAt());
        assertFalse(hasField(StaffActivationCode.class, "activationCode"));
        assertFalse(hasField(AuditLog.class, "activationCode"));
        assertFalse(hasField(AuditLog.class, "email"));

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        AuditLog audit = auditCaptor.getValue();
        assertEquals(ADMIN_ID, audit.getUserId());
        assertEquals("STAFF_ACCOUNT_CREATED", audit.getAction());
        assertEquals("USER", audit.getEntityType());
        assertEquals(STAFF_ID, audit.getEntityId());
    }

    @Test
    void staffCreationRateLimitScopeUsesAdminAndNormalizedEmailHmac() {
        service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID);

        verify(rateLimitEnforcementService).check(
                RateLimitPurpose.ADMIN_STAFF_CREATE,
                ADMIN_ID + ":" + EMAIL_HMAC);
    }

    @Test
    void reissuesCodeByRevokingTheOutstandingCodeAndAuditingOnlyActorAndTarget()
            throws Exception {
        User staff = pendingStaffUser("DOCTOR");
        StaffActivationCode previousCode = new StaffActivationCode();
        previousCode.setUserId(STAFF_ID);
        previousCode.setIssuedByUserId(ADMIN_ID);
        previousCode.setCodeHmac(new byte[32]);
        previousCode.setKeyVersion((short) 3);
        previousCode.setCreatedAt(OffsetDateTime.ofInstant(NOW.minusSeconds(60), ZoneOffset.UTC));
        previousCode.setExpiresAt(OffsetDateTime.ofInstant(NOW.plusSeconds(60), ZoneOffset.UTC));
        when(userRepository.findByIdForUpdate(STAFF_ID)).thenReturn(Optional.of(staff));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.of(previousCode));

        ReissuedStaffActivationCodeResponse response =
                service.reissueActivationCode(STAFF_ID, ADMIN_ID);

        assertEquals(STAFF_ID, response.staffAccountId());
        assertTrue(response.activationCode().matches("[A-Za-z0-9_-]{43}"));
        assertEquals(
                OffsetDateTime.ofInstant(NOW.plusSeconds(86400), ZoneOffset.UTC),
                response.expiresAt());
        assertEquals(OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC), previousCode.getRevokedAt());
        ArgumentCaptor<StaffActivationCode> codes =
                ArgumentCaptor.forClass(StaffActivationCode.class);
        verify(activationCodeRepository, org.mockito.Mockito.times(2))
                .saveAndFlush(codes.capture());
        StaffActivationCode replacement = codes.getAllValues().get(1);
        assertEquals(STAFF_ID, replacement.getUserId());
        assertEquals(ADMIN_ID, replacement.getIssuedByUserId());
        assertArrayEquals(ACTIVATION_DIGEST, replacement.getCodeHmac());
        assertEquals(3, replacement.getKeyVersion());
        verify(rateLimitEnforcementService).check(
                RateLimitPurpose.ADMIN_ACTIVATION_REISSUE,
                ADMIN_ID + ":" + STAFF_ID);

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        assertEquals(ADMIN_ID, auditCaptor.getValue().getUserId());
        assertEquals("STAFF_ACTIVATION_CODE_REISSUED", auditCaptor.getValue().getAction());
        assertEquals(STAFF_ID, auditCaptor.getValue().getEntityId());
        assertFalse(hasField(AuditLog.class, "activationCode"));
        assertTrue(AdminStaffAccountService.class
                .getMethod("reissueActivationCode", long.class, long.class)
                .isAnnotationPresent(Transactional.class));
    }

    @Test
    void reissueRejectsNonPendingOrNonStaffAccountsWithoutIssuingCode() {
        User customer = pendingStaffUser("CUSTOMER");
        when(userRepository.findByIdForUpdate(STAFF_ID)).thenReturn(Optional.of(customer));

        assertThrows(
                AdminStaffAccountService.StaffActivationCodeReissueException.class,
                () -> service.reissueActivationCode(STAFF_ID, ADMIN_ID));

        verify(activationCodeRepository, never()).saveAndFlush(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void activationCodeReissueRateLimitScopeUsesAdminAndTargetId() {
        when(userRepository.findByIdForUpdate(STAFF_ID))
                .thenReturn(Optional.of(pendingStaffUser("DOCTOR")));
        when(activationCodeRepository.findOutstandingForUpdateByUserId(STAFF_ID))
                .thenReturn(Optional.empty());

        service.reissueActivationCode(STAFF_ID, ADMIN_ID);

        verify(rateLimitEnforcementService).check(
                RateLimitPurpose.ADMIN_ACTIVATION_REISSUE,
                ADMIN_ID + ":" + STAFF_ID);
    }

    @Test
    void rejectsDuplicateEmailWithoutCreatingAnyRecords() {
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(new User()));

        assertThrows(
                UserCreationService.DuplicateEmailException.class,
                () -> service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID));

        verify(userRepository, never()).saveAndFlush(any(User.class));
        verify(activationCodeRepository, never()).saveAndFlush(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void activationPersistenceFailurePropagatesBeforeAuditWrite() {
        when(activationCodeRepository.saveAndFlush(any(StaffActivationCode.class)))
                .thenThrow(new DataIntegrityViolationException("synthetic constraint failure"));

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID));

        verify(auditLogRepository, never()).saveAndFlush(any(AuditLog.class));
    }

    @Test
    void activationCodeUniqueConstraintFailureIsNotReportedAsDuplicateEmail() {
        when(activationCodeRepository.saveAndFlush(any(StaffActivationCode.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "synthetic activation conflict",
                        new java.sql.SQLException("duplicate", "23505")));

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID));
    }

    @Test
    void encryptionFailureStopsActivationAndAuditWrites() {
        when(displayNameEncryptionService.encrypt(STAFF_ID, "Doctor Example"))
                .thenThrow(new IllegalStateException("synthetic encryption failure"));

        assertThrows(
                IllegalStateException.class,
                () -> service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID));

        verify(activationCodeRepository, never()).saveAndFlush(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void auditFailurePropagatesAfterActivationWriteAndMethodIsTransactional() throws Exception {
        when(auditLogRepository.saveAndFlush(any(AuditLog.class)))
                .thenThrow(new DataIntegrityViolationException("synthetic audit failure"));

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID));

        verify(activationCodeRepository).saveAndFlush(any(StaffActivationCode.class));
        assertTrue(AdminStaffAccountService.class
                .getMethod("create", CreateStaffAccountRequest.class, long.class)
                .isAnnotationPresent(Transactional.class));
    }

    @Test
    void uniqueEmailRaceIsTranslatedOnlyAroundUserInsert() throws Exception {
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "synthetic unique constraint",
                        new ConstraintViolationException(
                                "duplicate email_hmac",
                                new java.sql.SQLException("duplicate", "23505"),
                                "users_email_hmac_key")));

        assertThrows(
                UserCreationService.DuplicateEmailException.class,
                () -> service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID));

        verify(activationCodeRepository, never()).saveAndFlush(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void differentUserUniqueConstraintIsNotReportedAsDuplicateEmail() {
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "synthetic unrelated unique constraint",
                        new ConstraintViolationException(
                                "duplicate unrelated value",
                                new java.sql.SQLException("duplicate", "23505"),
                                "users_pkey")));

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service.create(request(StaffAccountRole.DOCTOR), ADMIN_ID));

        verify(activationCodeRepository, never()).saveAndFlush(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void listsOnlyStaffWithServerPaginationAndDecryptsNamesBoundToEachId() {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", STAFF_ID);
        user.setRole("DOCTOR");
        user.setAccountStatus(AccountStatus.PENDING_ACTIVATION);
        user.setEmailCiphertext(EMAIL_CIPHERTEXT);
        user.setDisplayNameCiphertext(DISPLAY_NAME_CIPHERTEXT);
        OffsetDateTime createdAt = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC);
        ReflectionTestUtils.setField(user, "createdAt", createdAt);
        when(emailEncryptionService.decrypt(EMAIL_CIPHERTEXT)).thenReturn(EMAIL);
        when(displayNameEncryptionService.decrypt(STAFF_ID, DISPLAY_NAME_CIPHERTEXT))
                .thenReturn("Doctor Example");
        when(userRepository.findByRoleIn(
                        org.mockito.ArgumentMatchers.eq(java.util.List.of("DOCTOR", "MANAGER")),
                        any(PageRequest.class)))
                .thenReturn(new PageImpl<>(java.util.List.of(user), PageRequest.of(
                        2, 10, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))), 31));

        var response = service.list(2, 10, null);

        assertEquals(2, response.page());
        assertEquals(10, response.size());
        assertEquals(31, response.totalElements());
        assertEquals(4, response.totalPages());
        assertEquals("Doctor Example", response.content().getFirst().displayName());
        assertEquals(EMAIL, response.content().getFirst().email());
        assertEquals(createdAt, response.content().getFirst().createdAt());
        verify(displayNameEncryptionService).decrypt(STAFF_ID, DISPLAY_NAME_CIPHERTEXT);
    }

    @Test
    void listGracefullyFallsBackWhenLegacyStaffHasNoDisplayNameCiphertext() {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", STAFF_ID);
        user.setRole("MANAGER");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setEmailCiphertext(EMAIL_CIPHERTEXT);
        user.setDisplayNameCiphertext(null);
        when(emailEncryptionService.decrypt(EMAIL_CIPHERTEXT)).thenReturn(EMAIL);
        when(userRepository.findByRoleIn(
                org.mockito.ArgumentMatchers.eq(java.util.List.of("DOCTOR", "MANAGER")),
                any(PageRequest.class)))
                .thenReturn(new PageImpl<>(java.util.List.of(user)));

        var response = service.list(0, 20, null);
        assertEquals(1, response.content().size());
        assertEquals(EMAIL, response.content().getFirst().displayName());
    }

    @Test
    void filtersByStatusAndRejectsOutOfRangePageSizes() {
        when(userRepository.findByRoleInAndAccountStatus(
                        any(), org.mockito.ArgumentMatchers.eq(AccountStatus.ACTIVE),
                        any(PageRequest.class)))
                .thenReturn(new PageImpl<>(java.util.List.of()));

        service.list(0, 100, AccountStatus.ACTIVE);

        verify(userRepository).findByRoleInAndAccountStatus(
                org.mockito.ArgumentMatchers.eq(java.util.List.of("DOCTOR", "MANAGER")),
                org.mockito.ArgumentMatchers.eq(AccountStatus.ACTIVE),
                any(PageRequest.class));
        assertThrows(
                AdminStaffAccountService.InvalidStaffAccountPageRequestException.class,
                () -> service.list(0, 101, null));
        assertThrows(
                AdminStaffAccountService.InvalidStaffAccountPageRequestException.class,
                () -> service.list(-1, 20, null));
    }

    private static CreateStaffAccountRequest request(StaffAccountRole role) {
        return new CreateStaffAccountRequest("  Doctor Example  ", " DOCTOR@example.invalid ", role);
    }

    private static User pendingStaffUser(String role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", STAFF_ID);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.PENDING_ACTIVATION);
        return user;
    }

    private static boolean hasField(Class<?> type, String fieldName) {
        try {
            type.getDeclaredField(fieldName);
            return true;
        } catch (NoSuchFieldException ignored) {
            return false;
        }
    }
}
