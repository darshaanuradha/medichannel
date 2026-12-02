package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.config.EmailHmacProperties;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.repository.UserRepository;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminAccountServiceTest {

    private static final String EMAIL = "  Synthetic.Doctor@Example.Invalid ";
    private static final String NORMALIZED_EMAIL = "synthetic.doctor@example.invalid";
    private static final String PASSWORD = "Synthetic-Staff-Password1";

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private EmailEncryptionService emailEncryptionService;
    private EmailHmacService emailHmacService;
    private AdminAccountService adminAccountService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        emailEncryptionService = new EmailEncryptionService(
                new EmailEncryptionProperties(Base64.getEncoder().encodeToString(new byte[32])));
        emailHmacService = new EmailHmacService(
                new EmailHmacProperties("synthetic-admin-account-hmac-key-material"));
        UserCreationService userCreationService = new UserCreationService(
                userRepository, passwordEncoder, emailEncryptionService, emailHmacService);
        adminAccountService = new AdminAccountService(
                userCreationService, userRepository, mock(JdbcTemplate.class));

        when(userRepository.findByEmailHmac(any())).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DOCTOR", "MANAGER"})
    void createsStaffAccountWithServerFixedRoleEncryptedEmailAndBcrypt(String role) {
        AdminAccountResponse response = adminAccountService.createStaffAccount(EMAIL, PASSWORD, role);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();

        assertEquals(role, saved.getRole());
        assertEquals(role, response.role());
        assertTrue(response.active());
        assertNotEquals(NORMALIZED_EMAIL, saved.getEmailCiphertext());
        assertEquals(NORMALIZED_EMAIL, emailEncryptionService.decrypt(saved.getEmailCiphertext()));
        assertEquals(emailHmacService.computeEmailHmac(NORMALIZED_EMAIL), saved.getEmailHmac());
        assertNotEquals(PASSWORD, saved.getPasswordHash());
        assertTrue(passwordEncoder.matches(PASSWORD, saved.getPasswordHash()));
        assertFalse(response.toString().contains(PASSWORD));
        assertFalse(response.toString().contains(NORMALIZED_EMAIL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "CUSTOMER", "doctor", "Manager", "UNKNOWN", ""})
    void rejectsRoleEscalationAndNonStaffRoles(String role) {
        assertThrows(
                AdminAccountService.InvalidStaffRoleException.class,
                () -> adminAccountService.createStaffAccount(EMAIL, PASSWORD, role));

        verify(userRepository, never()).findByEmailHmac(any());
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void rejectsNullRole() {
        assertThrows(
                AdminAccountService.InvalidStaffRoleException.class,
                () -> adminAccountService.createStaffAccount(EMAIL, PASSWORD, null));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void duplicateIdentityIsRejected() {
        when(userRepository.findByEmailHmac(emailHmacService.computeEmailHmac(NORMALIZED_EMAIL)))
                .thenReturn(Optional.of(new User()));

        assertThrows(
                UserCreationService.DuplicateEmailException.class,
                () -> adminAccountService.createStaffAccount(EMAIL, PASSWORD, "DOCTOR"));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void weakPasswordIsRejectedWithoutPersisting() {
        assertThrows(
                PasswordComplexityException.class,
                () -> adminAccountService.createStaffAccount(EMAIL, "weak", "MANAGER"));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }
}
