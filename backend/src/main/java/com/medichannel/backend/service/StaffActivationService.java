package com.medichannel.backend.service;

import com.medichannel.backend.dto.ActivateStaffRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.StaffActivationCode;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.StaffActivationCodeRepository;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffActivationService {

    private final UserRepository userRepository;
    private final StaffActivationCodeRepository activationCodeRepository;
    private final StaffAccountCreationAuditWriter auditWriter;
    private final ActivationCodeHmacService activationCodeHmacService;
    private final EmailHmacService emailHmacService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Autowired
    public StaffActivationService(
            UserRepository userRepository,
            StaffActivationCodeRepository activationCodeRepository,
            StaffAccountCreationAuditWriter auditWriter,
            ActivationCodeHmacService activationCodeHmacService,
            EmailHmacService emailHmacService,
            PasswordEncoder passwordEncoder) {
        this(
                userRepository,
                activationCodeRepository,
                auditWriter,
                activationCodeHmacService,
                emailHmacService,
                passwordEncoder,
                Clock.systemUTC());
    }

    StaffActivationService(
            UserRepository userRepository,
            StaffActivationCodeRepository activationCodeRepository,
            StaffAccountCreationAuditWriter auditWriter,
            ActivationCodeHmacService activationCodeHmacService,
            EmailHmacService emailHmacService,
            PasswordEncoder passwordEncoder,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.activationCodeRepository = Objects.requireNonNull(activationCodeRepository);
        this.auditWriter = Objects.requireNonNull(auditWriter);
        this.activationCodeHmacService =
                Objects.requireNonNull(activationCodeHmacService);
        this.emailHmacService = Objects.requireNonNull(emailHmacService);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public void activate(ActivateStaffRequest request) {
        Objects.requireNonNull(request, "Staff activation request must not be null");
        UserCreationService.validatePasswordComplexity(request.password());

        String normalizedEmail =
                UserCreationService.normalizeEmail(request.email());
        String emailHmac = emailHmacService.computeEmailHmac(normalizedEmail);

        Optional<User> lockedUser =
                userRepository.findByEmailHmacForUpdate(emailHmac);
        if (lockedUser.isEmpty()) {
            throw new InvalidStaffActivationException();
        }

        User user = lockedUser.get();
        if (user.getAccountStatus() != AccountStatus.PENDING_ACTIVATION
                || !isStaffRole(user.getRole())) {
            throw new InvalidStaffActivationException();
        }

        Long userId = user.getId();
        if (userId == null || userId <= 0) {
            throw new InvalidStaffActivationException();
        }

        Optional<StaffActivationCode> lockedCode =
                activationCodeRepository.findOutstandingForUpdateByUserId(userId);
        if (lockedCode.isEmpty()) {
            throw new InvalidStaffActivationException();
        }

        StaffActivationCode activationCode = lockedCode.get();
        OffsetDateTime now = OffsetDateTime.now(clock);

        if (user.getAccountStatus() != AccountStatus.PENDING_ACTIVATION
                || activationCode.getConsumedAt() != null
                || activationCode.getRevokedAt() != null
                || activationCode.getExpiresAt() == null
                || !activationCode.getExpiresAt().isAfter(now)
                || activationCode.getCodeHmac() == null
                || !verifyActivationCode(activationCode, request.activationCode())) {
            throw new InvalidStaffActivationException();
        }

        String passwordHash = passwordEncoder.encode(request.password());
        user.setPasswordHash(passwordHash);
        user.setAccountStatus(AccountStatus.ACTIVE);
        activationCode.setConsumedAt(now);

        userRepository.saveAndFlush(user);
        activationCodeRepository.saveAndFlush(activationCode);
        auditWriter.recordActivated(userId, userId);
    }

    private static boolean isStaffRole(String role) {
        return "DOCTOR".equals(role) || "MANAGER".equals(role);
    }

    private boolean verifyActivationCode(
            StaffActivationCode activationCode,
            String plaintextActivationCode) {
        try {
            return activationCodeHmacService.verify(
                    activationCode.getKeyVersion(),
                    plaintextActivationCode,
                    activationCode.getCodeHmac());
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public static final class InvalidStaffActivationException
            extends RuntimeException {
    }
}
