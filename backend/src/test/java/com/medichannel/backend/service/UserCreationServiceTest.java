package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.config.EmailHmacProperties;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.repository.UserRepository;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.lang.reflect.Field;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

class UserCreationServiceTest {

    private static final String PLAINTEXT_EMAIL = "  SYNTHETIC.User@Example.Invalid  ";
    private static final String NORMALIZED_EMAIL = "synthetic.user@example.invalid";
    private static final String PASSWORD = "Synthetic-Password1";
    private static final String ROLE = "CUSTOMER";
    private static final String HMAC_KEY = "synthetic-user-creation-hmac-key-material";
    private static final String ENCRYPTION_KEY =
            Base64.getEncoder().encodeToString(new byte[32]);

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private EmailEncryptionService emailEncryptionService;
    private EmailHmacService emailHmacService;
    private UserCreationService userCreationService;

    @BeforeEach
    void setUp() {
        userRepository = org.mockito.Mockito.mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        emailEncryptionService = new EmailEncryptionService(
                new EmailEncryptionProperties(ENCRYPTION_KEY));
        emailHmacService = new EmailHmacService(new EmailHmacProperties(HMAC_KEY));
        userCreationService = new UserCreationService(
                userRepository, passwordEncoder, emailEncryptionService, emailHmacService);
        when(userRepository.findByEmailHmac(any())).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void persistsEncryptedNormalizedEmailAndItsHmac() {
        User createdUser = userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE);

        assertTrue(createdUser.getEmailCiphertext().startsWith("v1:"));
        assertNotEquals(NORMALIZED_EMAIL, createdUser.getEmailCiphertext());
        assertEquals(NORMALIZED_EMAIL, emailEncryptionService.decrypt(createdUser.getEmailCiphertext()));
        assertEquals(
                emailHmacService.computeEmailHmac(NORMALIZED_EMAIL),
                createdUser.getEmailHmac());
        assertTrue(createdUser.getEmailHmac().matches("[0-9a-f]{64}"));
        assertEquals(ROLE, createdUser.getRole());
        assertEquals(AccountStatus.ACTIVE, createdUser.getAccountStatus());
        verify(userRepository).saveAndFlush(createdUser);
    }

    @Test
    void mapsAccountStatusToV6StringColumnWithoutMappingLegacyActive() throws Exception {
        Field statusField = User.class.getDeclaredField("accountStatus");

        assertEquals(EnumType.STRING, statusField.getAnnotation(Enumerated.class).value());
        assertEquals("account_status", statusField.getAnnotation(Column.class).name());
        assertThrows(NoSuchFieldException.class, () -> User.class.getDeclaredField("active"));
    }

    @Test
    void usesTheSameNormalizedEmailForEncryptionAndHmac() {
        User createdUser = userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE);

        String decryptedEmail = emailEncryptionService.decrypt(createdUser.getEmailCiphertext());
        String expectedHmac = emailHmacService.computeEmailHmac(decryptedEmail);

        assertEquals(NORMALIZED_EMAIL, decryptedEmail);
        assertEquals(expectedHmac, createdUser.getEmailHmac());
    }

    @Test
    void createsDifferentCiphertextEnvelopesForTheSameEmail() {
        User first = userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE);
        User second = userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE);

        assertNotEquals(first.getEmailCiphertext(), second.getEmailCiphertext());
        assertEquals(first.getEmailHmac(), second.getEmailHmac());
    }

    @Test
    void rejectsAnEmailWhoseHmacAlreadyExists() {
        String emailHmac = emailHmacService.computeEmailHmac(NORMALIZED_EMAIL);
        when(userRepository.findByEmailHmac(emailHmac)).thenReturn(Optional.of(new User()));

        assertThrows(
                UserCreationService.DuplicateEmailException.class,
                () -> userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void translatesConcurrentUniqueEmailConflictsWithoutExposingPersistenceDetails() {
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "sensitive persistence detail",
                        new ConstraintViolationException(
                                "duplicate email_hmac",
                                new SQLException("sensitive persistence detail", "23505"),
                                "users_email_hmac_key")));

        UserCreationService.DuplicateEmailException exception = assertThrows(
                UserCreationService.DuplicateEmailException.class,
                () -> userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE));

        assertEquals("A user with this email already exists", exception.getMessage());
    }

    @Test
    void doesNotTranslateAnUnrelatedUniqueConstraintToDuplicateEmail() {
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "synthetic unrelated constraint",
                        new ConstraintViolationException(
                                "duplicate unrelated value",
                                new SQLException("sensitive persistence detail", "23505"),
                                "users_pkey")));

        assertThrows(
                UserCreationService.UserCreationException.class,
                () -> userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE));
    }

    @Test
    void doesNotPersistWhenEncryptionFails() {
        EmailEncryptionService failingEncryptionService =
                org.mockito.Mockito.mock(EmailEncryptionService.class);
        when(failingEncryptionService.encrypt(NORMALIZED_EMAIL))
                .thenThrow(new IllegalStateException("synthetic encryption failure"));
        UserCreationService service = new UserCreationService(
                userRepository, passwordEncoder, failingEncryptionService, emailHmacService);

        assertThrows(
                IllegalStateException.class,
                () -> service.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void doesNotPersistWhenEncryptionConfigurationIsUnavailable() {
        EmailEncryptionService unconfiguredEncryptionService =
                org.mockito.Mockito.mock(EmailEncryptionService.class);
        when(unconfiguredEncryptionService.encrypt(NORMALIZED_EMAIL))
                .thenThrow(new IllegalStateException("synthetic missing encryption key"));
        UserCreationService service = new UserCreationService(
                userRepository, passwordEncoder, unconfiguredEncryptionService, emailHmacService);

        assertThrows(
                IllegalStateException.class,
                () -> service.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void hashesPasswordWithTheConfiguredPasswordEncoder() {
        User createdUser = userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE);

        assertNotEquals(PASSWORD, createdUser.getPasswordHash());
        assertTrue(passwordEncoder.matches(PASSWORD, createdUser.getPasswordHash()));
    }

    @Test
    void acceptsPasswordMeetingPolicyAtEightCharacterBoundary() {
        User createdUser = userCreationService.createUser(PLAINTEXT_EMAIL, "Aa1!bcde", ROLE);

        assertTrue(passwordEncoder.matches("Aa1!bcde", createdUser.getPasswordHash()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Aa1!bcd",
        "1234567!",
        "Abcdefg!",
        "Abcdefg1"
    })
    void rejectsPasswordMissingLengthOrARequiredCharacterCategory(String password) {
        PasswordComplexityException exception = assertThrows(
                PasswordComplexityException.class,
                () -> userCreationService.createUser(PLAINTEXT_EMAIL, password, ROLE));

        assertEquals(
                "Password must be at least 8 characters and contain a letter, a number, and a symbol",
                exception.getMessage());
        assertFalse(exception.getMessage().contains(password));
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void doesNotTrimOrModifyPasswords() {
        String password = " Aa1bcde";
        User createdUser = userCreationService.createUser(PLAINTEXT_EMAIL, password, ROLE);

        assertTrue(passwordEncoder.matches(password, createdUser.getPasswordHash()));
        assertFalse(passwordEncoder.matches(password.trim(), createdUser.getPasswordHash()));
    }

    @Test
    void sensitiveGettersAreIgnoredByJsonSerialization() throws Exception {
        assertTrue(User.class.getMethod("getEmailCiphertext").isAnnotationPresent(JsonIgnore.class));
        assertTrue(User.class.getMethod("getEmailHmac").isAnnotationPresent(JsonIgnore.class));
        assertTrue(User.class.getMethod("getDisplayNameCiphertext").isAnnotationPresent(JsonIgnore.class));
        assertTrue(User.class.getMethod("getPasswordHash").isAnnotationPresent(JsonIgnore.class));
    }

    @Test
    void userCreationIsTransactional() throws Exception {
        Transactional transactional = UserCreationService.class
                .getMethod("createUser", String.class, String.class, String.class)
                .getAnnotation(Transactional.class);

        assertTrue(transactional != null);
    }

    @Test
    void onlyPersistsCiphertextHmacAndPasswordHashForEmailAndPassword() {
        userCreationService.createUser(PLAINTEXT_EMAIL, PASSWORD, ROLE);
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        User persistedUser = userCaptor.getValue();

        assertEquals(NORMALIZED_EMAIL, emailEncryptionService.decrypt(persistedUser.getEmailCiphertext()));
        assertEquals(
                emailHmacService.computeEmailHmac(NORMALIZED_EMAIL),
                persistedUser.getEmailHmac());
        assertTrue(passwordEncoder.matches(PASSWORD, persistedUser.getPasswordHash()));
        assertNotEquals(NORMALIZED_EMAIL, persistedUser.getEmailCiphertext());
    }
}
