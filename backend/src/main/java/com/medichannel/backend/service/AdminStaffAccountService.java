package com.medichannel.backend.service;

import com.medichannel.backend.dto.CreateStaffAccountRequest;
import com.medichannel.backend.dto.CreatedStaffAccountResponse;
import com.medichannel.backend.dto.ReissuedStaffActivationCodeResponse;
import com.medichannel.backend.dto.StaffAccountPageResponse;
import com.medichannel.backend.dto.StaffAccountRole;
import com.medichannel.backend.dto.StaffAccountSummary;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.StaffActivationCode;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.StaffActivationCodeRepository;
import com.medichannel.backend.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminStaffAccountService {

    private static final List<String> STAFF_ROLES = List.of("DOCTOR", "MANAGER");
    public static final int MAX_PAGE_SIZE = 100;
    private static final int RANDOM_SECRET_BYTES = 32;
    private static final Duration ACTIVATION_CODE_LIFETIME = Duration.ofHours(24);

    private final UserRepository userRepository;
    private final StaffActivationCodeRepository activationCodeRepository;
    private final StaffAccountCreationAuditWriter auditWriter;
    private final PasswordEncoder passwordEncoder;
    private final EmailEncryptionService emailEncryptionService;
    private final EmailHmacService emailHmacService;
    private final StaffDisplayNameEncryptionService displayNameEncryptionService;
    private final ActivationCodeHmacService activationCodeHmacService;
    private final RateLimitEnforcementService rateLimitEnforcementService;
    private final Clock clock;
    private final SecureRandom secureRandom;

    @Autowired
    public AdminStaffAccountService(
            UserRepository userRepository,
            StaffActivationCodeRepository activationCodeRepository,
            StaffAccountCreationAuditWriter auditWriter,
            PasswordEncoder passwordEncoder,
            EmailEncryptionService emailEncryptionService,
            EmailHmacService emailHmacService,
            StaffDisplayNameEncryptionService displayNameEncryptionService,
            ActivationCodeHmacService activationCodeHmacService,
            RateLimitEnforcementService rateLimitEnforcementService) {
        this(
                userRepository,
                activationCodeRepository,
                auditWriter,
                passwordEncoder,
                emailEncryptionService,
                emailHmacService,
                displayNameEncryptionService,
                activationCodeHmacService,
                rateLimitEnforcementService,
                Clock.systemUTC(),
                new SecureRandom());
    }

    AdminStaffAccountService(
            UserRepository userRepository,
            StaffActivationCodeRepository activationCodeRepository,
            StaffAccountCreationAuditWriter auditWriter,
            PasswordEncoder passwordEncoder,
            EmailEncryptionService emailEncryptionService,
            EmailHmacService emailHmacService,
            StaffDisplayNameEncryptionService displayNameEncryptionService,
            ActivationCodeHmacService activationCodeHmacService,
            RateLimitEnforcementService rateLimitEnforcementService,
            Clock clock,
            SecureRandom secureRandom) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.activationCodeRepository = Objects.requireNonNull(activationCodeRepository);
        this.auditWriter = Objects.requireNonNull(auditWriter);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.emailEncryptionService = Objects.requireNonNull(emailEncryptionService);
        this.emailHmacService = Objects.requireNonNull(emailHmacService);
        this.displayNameEncryptionService =
                Objects.requireNonNull(displayNameEncryptionService);
        this.activationCodeHmacService = Objects.requireNonNull(activationCodeHmacService);
        this.rateLimitEnforcementService =
                Objects.requireNonNull(rateLimitEnforcementService);
        this.clock = Objects.requireNonNull(clock);
        this.secureRandom = Objects.requireNonNull(secureRandom);
    }

    @Transactional
    public CreatedStaffAccountResponse create(
            CreateStaffAccountRequest request,
            long adminId) {
        Objects.requireNonNull(request, "Staff account request must not be null");
        if (adminId <= 0) {
            throw new IllegalArgumentException("Administrator ID must be positive");
        }
        String displayName = normalizeDisplayName(request.displayName());
        String email = UserCreationService.normalizeEmail(request.email());
        String emailHmac = emailHmacService.computeEmailHmac(email);
        rateLimitEnforcementService.check(
                RateLimitPurpose.ADMIN_STAFF_CREATE,
                adminId + ":" + emailHmac);
        Optional<User> existingUser = userRepository.findByEmailHmac(emailHmac);
        if (existingUser.isPresent()) {
            throw new UserCreationService.DuplicateEmailException();
        }

        String activationCode = generateSecret();
        VersionedDigest activationDigest =
                activationCodeHmacService.computeForActiveKey(activationCode);
        String placeholderPassword = generateSecret();

        User user = new User();
        user.setEmailCiphertext(emailEncryptionService.encrypt(email));
        user.setEmailHmac(emailHmac);
        user.setPasswordHash(passwordEncoder.encode(placeholderPassword));
        user.setRole(request.role().name());
        user.setAccountStatus(AccountStatus.PENDING_ACTIVATION);

        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            if (UniqueConstraintViolationClassifier.isEmailHmacViolation(exception)) {
                throw new UserCreationService.DuplicateEmailException();
            }
            throw exception;
        }

        Long userId = user.getId();
        if (userId == null || userId <= 0) {
            throw new IllegalStateException("Staff account was not assigned a database ID");
        }

        user.setDisplayNameCiphertext(
                displayNameEncryptionService.encrypt(userId, displayName));
        user.setUpdatedAt(OffsetDateTime.now(clock));
        userRepository.saveAndFlush(user);

        OffsetDateTime createdAt = OffsetDateTime.now(clock);
        OffsetDateTime expiresAt = createdAt.plus(ACTIVATION_CODE_LIFETIME);
        StaffActivationCode activationRecord = new StaffActivationCode();
        activationRecord.setUserId(userId);
        activationRecord.setIssuedByUserId(adminId);
        activationRecord.setCodeHmac(activationDigest.digest());
        activationRecord.setKeyVersion(activationDigest.keyVersion());
        activationRecord.setCreatedAt(createdAt);
        activationRecord.setExpiresAt(expiresAt);
        activationCodeRepository.saveAndFlush(activationRecord);

        auditWriter.recordCreated(adminId, userId);

        return new CreatedStaffAccountResponse(
                userId,
                displayName,
                email,
                request.role(),
                AccountStatus.PENDING_ACTIVATION,
                activationCode,
                expiresAt);
    }

    @Transactional
    public ReissuedStaffActivationCodeResponse reissueActivationCode(
            long staffAccountId,
            long adminId) {
        if (adminId <= 0) {
            throw new IllegalArgumentException("Administrator ID must be positive");
        }
        rateLimitEnforcementService.check(
                RateLimitPurpose.ADMIN_ACTIVATION_REISSUE,
                adminId + ":" + staffAccountId);

        User user = userRepository.findByIdForUpdate(staffAccountId)
                .filter(account -> isEligiblePendingStaff(account))
                .orElseThrow(StaffActivationCodeReissueException::new);

        Long userId = user.getId();
        if (userId == null || userId <= 0) {
            throw new StaffActivationCodeReissueException();
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        Optional<StaffActivationCode> outstanding =
                activationCodeRepository.findOutstandingForUpdateByUserId(userId);
        outstanding.ifPresent(code -> {
            code.setRevokedAt(now);
            activationCodeRepository.saveAndFlush(code);
        });

        String activationCode = generateSecret();
        VersionedDigest activationDigest =
                activationCodeHmacService.computeForActiveKey(activationCode);
        OffsetDateTime expiresAt = now.plus(ACTIVATION_CODE_LIFETIME);
        StaffActivationCode replacement = new StaffActivationCode();
        replacement.setUserId(userId);
        replacement.setIssuedByUserId(adminId);
        replacement.setCodeHmac(activationDigest.digest());
        replacement.setKeyVersion(activationDigest.keyVersion());
        replacement.setCreatedAt(now);
        replacement.setExpiresAt(expiresAt);
        activationCodeRepository.saveAndFlush(replacement);
        auditWriter.recordActivationCodeReissued(adminId, userId);

        return new ReissuedStaffActivationCodeResponse(
                userId,
                activationCode,
                expiresAt);
    }

    @Transactional(readOnly = true)
    public StaffAccountPageResponse list(
            int page,
            int size,
            AccountStatus status) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidStaffAccountPageRequestException();
        }
        PageRequest pageRequest = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<User> users = status == null
                ? userRepository.findByRoleIn(STAFF_ROLES, pageRequest)
                : userRepository.findByRoleInAndAccountStatus(STAFF_ROLES, status, pageRequest);

        List<StaffAccountSummary> summaries = users.getContent().stream()
                .map(this::toSummary)
                .toList();
        return new StaffAccountPageResponse(
                summaries,
                users.getNumber(),
                users.getSize(),
                users.getTotalElements(),
                users.getTotalPages());
    }

    private StaffAccountSummary toSummary(User user) {
        Long userId = user.getId();
        if (userId == null || userId <= 0) {
            throw new IllegalStateException("Staff account has no database ID");
        }
        String decryptedEmail = emailEncryptionService.decrypt(user.getEmailCiphertext());
        String encryptedDisplayName = user.getDisplayNameCiphertext();
        String displayName = (encryptedDisplayName != null && !encryptedDisplayName.isBlank())
                ? displayNameEncryptionService.decrypt(userId, encryptedDisplayName)
                : (decryptedEmail != null && !decryptedEmail.isBlank() ? decryptedEmail : "Staff #" + userId);
        return new StaffAccountSummary(
                userId,
                displayName,
                decryptedEmail,
                user.getRole(),
                user.getAccountStatus(),
                user.getCreatedAt());
    }

    private String generateSecret() {
        byte[] bytes = new byte[RANDOM_SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String normalizeDisplayName(String displayName) {
        if (displayName == null) {
            throw new IllegalArgumentException("Display name must not be null");
        }
        String normalized = displayName.trim();
        if (normalized.isEmpty() || normalized.length() > 200) {
            throw new IllegalArgumentException("Display name is invalid");
        }
        return normalized;
    }

    private static boolean isEligiblePendingStaff(User user) {
        return user.getAccountStatus() == AccountStatus.PENDING_ACTIVATION
                && STAFF_ROLES.contains(user.getRole());
    }

    public static final class InvalidStaffAccountPageRequestException
            extends RuntimeException {
    }

    public static final class StaffActivationCodeReissueException
            extends RuntimeException {
    }
}
