package com.medichannel.backend.service;

import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationService {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";
    private static final int MAX_FAILED_LOGIN_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailHmacService emailHmacService;
    private final JwtService jwtService;
    private final Clock clock;
    private final String dummyPasswordHash;

    @Autowired
    public AuthenticationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmailHmacService emailHmacService,
            JwtService jwtService) {
        this(userRepository, passwordEncoder, emailHmacService, jwtService, Clock.systemUTC());
    }

    AuthenticationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmailHmacService emailHmacService,
            JwtService jwtService,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.emailHmacService = Objects.requireNonNull(emailHmacService);
        this.jwtService = Objects.requireNonNull(jwtService);
        this.clock = Objects.requireNonNull(clock);
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional(noRollbackFor = {
        BadCredentialsException.class,
        StaffPasswordService.PasswordChangeRequiredException.class
    })
    public AuthenticationResult authenticate(LoginRequest request) {
        Objects.requireNonNull(request, "Login request must not be null");

        String emailHmac = emailHmacService.computeEmailHmac(request.email());
        Optional<User> userResult = userRepository.findByEmailHmacForUpdate(emailHmac);
        String passwordHash = userResult
                .map(User::getPasswordHash)
                .orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);

        if (userResult.isEmpty()) {
            throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        User user = userResult.get();
        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        boolean expiredLock = false;
        if (user.isLocked()) {
            OffsetDateTime lockedUntil = user.getLockedUntil();
            if (lockedUntil == null || lockedUntil.isAfter(now)) {
                throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
            }
            resetLockout(user);
            expiredLock = true;
        }

        if (!passwordMatches) {
            int failedAttempts = Math.addExact(user.getFailedLoginAttempts(), 1);
            user.setFailedLoginAttempts(failedAttempts);
            if (failedAttempts >= MAX_FAILED_LOGIN_ATTEMPTS) {
                user.setLocked(true);
                user.setLockedUntil(now.plus(LOCK_DURATION));
            }
            throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        if (!expiredLock) {
            resetLockout(user);
        }
        // AD-03 (proposed — pending TL-02 review): an ADMIN-issued temporary password never
        // yields a session. Expired ones are rejected like a wrong password; valid ones must be
        // replaced through the first-login password change first.
        if (user.isMustChangePassword()) {
            if (StaffPasswordService.isTemporaryPasswordExpired(user, now)) {
                throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
            }
            throw new StaffPasswordService.PasswordChangeRequiredException();
        }
        String canonicalRole = resolveCanonicalRole(user.getRole());
        Long userId = user.getId();
        if (userId == null) {
            throw new IllegalStateException("Authenticated user has no identifier");
        }

        return new AuthenticationResult(
                jwtService.generateToken(userId.toString(), canonicalRole));
    }

    private static void resetLockout(User user) {
        user.setFailedLoginAttempts(0);
        user.setLocked(false);
        user.setLockedUntil(null);
    }

    private static String resolveCanonicalRole(String storedRole) {
        if (storedRole == null) {
            throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }
        return switch (storedRole) {
            case "ADMIN" -> "ADMIN";
            case "CUSTOMER" -> "CUSTOMER";
            case "DOCTOR" -> "DOCTOR";
            case "MANAGER" -> "MANAGER";
            default -> throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        };
    }
}
