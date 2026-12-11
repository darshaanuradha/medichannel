package com.medichannel.backend.service;

import com.medichannel.backend.dto.AdminPasswordResetResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AD-03 (proposed — pending TL-01/TL-02/TL-03 review): staff password reset and first-login change.
 *
 * <p>An ADMIN resets a DOCTOR or MANAGER password. The server generates a random temporary
 * password, stores only its BCrypt hash, and returns the plaintext exactly once for out-of-band
 * delivery. Until the staff member replaces it, login does not issue a session, and the temporary
 * password expires after {@link #TEMPORARY_PASSWORD_LIFETIME}. Credentials are never logged.
 */
@Service
public class StaffPasswordService {

    public static final Duration TEMPORARY_PASSWORD_LIFETIME = Duration.ofHours(24);

    private static final Set<String> RESETTABLE_ROLES = Set.of("DOCTOR", "MANAGER");
    // Mirrors the login lockout policy in AuthenticationService (TL-owned) so the first-login
    // endpoint cannot be used to brute-force a temporary password.
    private static final int MAX_FAILED_LOGIN_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private static final int TEMPORARY_PASSWORD_LENGTH = 16;
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "!@#$%^&*-_=+?";
    private static final String ALPHABET = LETTERS + DIGITS + SYMBOLS;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailHmacService emailHmacService;
    private final AdminAuditWriter auditWriter;
    private final SecureRandom secureRandom;
    private final Clock clock;
    private final String dummyPasswordHash;

    @Autowired
    public StaffPasswordService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmailHmacService emailHmacService,
            AdminAuditWriter auditWriter) {
        this(userRepository, passwordEncoder, emailHmacService, auditWriter,
                new SecureRandom(), Clock.systemUTC());
    }

    StaffPasswordService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmailHmacService emailHmacService,
            AdminAuditWriter auditWriter,
            SecureRandom secureRandom,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.emailHmacService = Objects.requireNonNull(emailHmacService);
        this.auditWriter = Objects.requireNonNull(auditWriter);
        this.secureRandom = Objects.requireNonNull(secureRandom);
        this.clock = Objects.requireNonNull(clock);
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    // ---- ADMIN reset ----

    @Transactional
    public AdminPasswordResetResponse resetStaffPassword(Long actingAdminId, Long targetUserId) {
        Objects.requireNonNull(actingAdminId, "Acting admin id must not be null");
        if (targetUserId == null) {
            throw new AdminAccountService.AccountNotFoundException();
        }
        if (actingAdminId.equals(targetUserId)) {
            throw new PasswordResetNotAllowedException();
        }

        User user = userRepository.findByIdForUpdate(targetUserId)
                .orElseThrow(AdminAccountService.AccountNotFoundException::new);
        if (!RESETTABLE_ROLES.contains(user.getRole())
                || user.getAccountStatus() == AccountStatus.PENDING_ACTIVATION) {
            throw new PasswordResetNotAllowedException();
        }

        String temporaryPassword = generateTemporaryPassword();
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime expiresAt = now.plus(TEMPORARY_PASSWORD_LIFETIME);
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        user.setMustChangePassword(true);
        user.setTemporaryPasswordExpiresAt(expiresAt);
        user.setUpdatedAt(now);
        resetLockout(user);
        userRepository.saveAndFlush(user);
        auditWriter.recordUserEvent(actingAdminId, AdminAuditAction.STAFF_PASSWORD_RESET, user.getId());

        return new AdminPasswordResetResponse(
                String.valueOf(user.getId()), user.getRole(), temporaryPassword, expiresAt);
    }

    // ---- First-login change ----

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public void completeFirstLoginChange(String email, String temporaryPassword, String newPassword) {
        if (email == null || temporaryPassword == null || newPassword == null) {
            throw new BadCredentialsException("Invalid email or password");
        }

        Optional<User> userResult = userRepository.findByEmailHmacForUpdate(
                emailHmacService.computeEmailHmac(email));
        // Always run one BCrypt comparison so unknown accounts take the same time.
        boolean temporaryMatches = passwordEncoder.matches(
                temporaryPassword,
                userResult.map(User::getPasswordHash).orElse(dummyPasswordHash));

        if (userResult.isEmpty()) {
            throw new BadCredentialsException("Invalid email or password");
        }
        User user = userResult.get();
        OffsetDateTime now = OffsetDateTime.now(clock);

        if (user.getAccountStatus() != AccountStatus.ACTIVE || !user.isMustChangePassword()) {
            throw new BadCredentialsException("Invalid email or password");
        }
        if (user.isLocked()) {
            OffsetDateTime lockedUntil = user.getLockedUntil();
            if (lockedUntil == null || lockedUntil.isAfter(now)) {
                throw new BadCredentialsException("Invalid email or password");
            }
            resetLockout(user);
        }
        if (isTemporaryPasswordExpired(user, now)) {
            throw new BadCredentialsException("Invalid email or password");
        }
        if (!temporaryMatches) {
            int failedAttempts = Math.addExact(user.getFailedLoginAttempts(), 1);
            user.setFailedLoginAttempts(failedAttempts);
            if (failedAttempts >= MAX_FAILED_LOGIN_ATTEMPTS) {
                user.setLocked(true);
                user.setLockedUntil(now.plus(LOCK_DURATION));
            }
            throw new BadCredentialsException("Invalid email or password");
        }

        UserCreationService.validatePasswordComplexity(newPassword);
        if (newPassword.equals(temporaryPassword)) {
            throw new NewPasswordReusedException();
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.setTemporaryPasswordExpiresAt(null);
        user.setUpdatedAt(now);
        resetLockout(user);
        userRepository.saveAndFlush(user);
        // The staff member is both actor and target. Failed attempts are not recorded here (TL-02).
        auditWriter.recordUserEvent(
                user.getId(), AdminAuditAction.FIRST_LOGIN_PASSWORD_CHANGED, user.getId());
    }

    /** Used by login: a temporary password past its expiry is no longer accepted. */
    public static boolean isTemporaryPasswordExpired(User user, OffsetDateTime now) {
        OffsetDateTime expiresAt = user.getTemporaryPasswordExpiresAt();
        return user.isMustChangePassword() && (expiresAt == null || !expiresAt.isAfter(now));
    }

    String generateTemporaryPassword() {
        char[] password = new char[TEMPORARY_PASSWORD_LENGTH];
        password[0] = pick(LETTERS);
        password[1] = pick(DIGITS);
        password[2] = pick(SYMBOLS);
        for (int index = 3; index < password.length; index++) {
            password[index] = pick(ALPHABET);
        }
        for (int index = password.length - 1; index > 0; index--) {
            int swap = secureRandom.nextInt(index + 1);
            char held = password[index];
            password[index] = password[swap];
            password[swap] = held;
        }
        return new String(password);
    }

    private char pick(String characters) {
        return characters.charAt(secureRandom.nextInt(characters.length()));
    }

    private static void resetLockout(User user) {
        user.setFailedLoginAttempts(0);
        user.setLocked(false);
        user.setLockedUntil(null);
    }

    public static final class PasswordResetNotAllowedException extends RuntimeException {

        public PasswordResetNotAllowedException() {
            super("Password reset is not allowed for this account");
        }
    }

    public static final class NewPasswordReusedException extends RuntimeException {

        public NewPasswordReusedException() {
            super("New password must differ from the temporary password");
        }
    }

    /** Thrown by login when the correct temporary password is used before it has been changed. */
    public static final class PasswordChangeRequiredException extends RuntimeException {

        public PasswordChangeRequiredException() {
            super("Password change required");
        }
    }
}
