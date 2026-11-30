package com.medichannel.backend.service;

import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.repository.UserRepository;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserCreationService {

    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailEncryptionService emailEncryptionService;
    private final EmailHmacService emailHmacService;

    public UserCreationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmailEncryptionService emailEncryptionService,
            EmailHmacService emailHmacService) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.emailEncryptionService = Objects.requireNonNull(emailEncryptionService);
        this.emailHmacService = Objects.requireNonNull(emailHmacService);
    }

    @Transactional
    public User createUser(String plaintextEmail, String plaintextPassword, String role) {
        String normalizedEmail = normalizeEmail(plaintextEmail);
        validatePasswordComplexity(plaintextPassword);
        Objects.requireNonNull(role, "Role must not be null");

        String emailHmac = emailHmacService.computeEmailHmac(normalizedEmail);
        Optional<User> existingUser = userRepository.findByEmailHmac(emailHmac);
        if (existingUser.isPresent()) {
            throw new DuplicateEmailException();
        }

        String emailCiphertext = emailEncryptionService.encrypt(normalizedEmail);
        String passwordHash = passwordEncoder.encode(plaintextPassword);

        User user = new User();
        user.setEmailCiphertext(emailCiphertext);
        user.setEmailHmac(emailHmac);
        user.setPasswordHash(passwordHash);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);

        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            if (isUniqueConstraintViolation(exception)) {
                throw new DuplicateEmailException();
            }
            throw new UserCreationException();
        }
    }

    private static String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email must not be null");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isEmpty()) {
            throw new IllegalArgumentException("Email must not be blank");
        }
        return normalizedEmail;
    }

    private static void validatePasswordComplexity(String password) {
        if (password == null) {
            throw new PasswordComplexityException();
        }

        int characterCount = password.codePointCount(0, password.length());
        boolean hasLetter = false;
        boolean hasDigit = false;
        boolean hasSymbol = false;

        for (int offset = 0; offset < password.length();) {
            int codePoint = password.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isLetter(codePoint)) {
                hasLetter = true;
            } else if (Character.isDigit(codePoint)) {
                hasDigit = true;
            } else {
                hasSymbol = true;
            }
        }

        if (characterCount < 8 || !hasLetter || !hasDigit || !hasSymbol) {
            throw new PasswordComplexityException();
        }
    }

    private static boolean isUniqueConstraintViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    public static final class DuplicateEmailException extends RuntimeException {

        public DuplicateEmailException() {
            super("A user with this email already exists");
        }
    }

    public static final class UserCreationException extends RuntimeException {

        public UserCreationException() {
            super("Unable to create user due to a data conflict");
        }
    }
}
