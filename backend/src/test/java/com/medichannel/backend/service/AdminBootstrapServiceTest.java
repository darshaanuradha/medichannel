package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.config.EmailHmacProperties;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.repository.UserRepository;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

class AdminBootstrapServiceTest {

    private static final String EMAIL = "  Synthetic.Admin@Example.Invalid ";
    private static final String NORMALIZED_EMAIL = "synthetic.admin@example.invalid";
    private static final String PASSWORD = "Synthetic-Admin-Password1";

    private JdbcTemplate jdbcTemplate;
    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private EmailEncryptionService emailEncryptionService;
    private EmailHmacService emailHmacService;
    private UserCreationService userCreationService;
    private AdminBootstrapService adminBootstrapService;

    @BeforeEach
    void setUp() {
        jdbcTemplate = org.mockito.Mockito.mock(JdbcTemplate.class);
        userRepository = org.mockito.Mockito.mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        emailEncryptionService = new EmailEncryptionService(
                new EmailEncryptionProperties(Base64.getEncoder().encodeToString(new byte[32])));
        emailHmacService = new EmailHmacService(
                new EmailHmacProperties("synthetic-admin-bootstrap-hmac-key-material"));
        userCreationService = new UserCreationService(
                userRepository,
                passwordEncoder,
                emailEncryptionService,
                emailHmacService);
        adminBootstrapService = new AdminBootstrapService(
                jdbcTemplate, userRepository, userCreationService);
        when(userRepository.findByEmailHmac(any())).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsFirstAdminUsingEncryptedEmailHmacAndBcrypt() {
        when(userRepository.existsByRole("ADMIN")).thenReturn(false);

        assertTrue(adminBootstrapService.createFirstAdmin(EMAIL, PASSWORD));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        User createdUser = userCaptor.getValue();
        assertEquals("ADMIN", createdUser.getRole());
        assertEquals(AccountStatus.ACTIVE, createdUser.getAccountStatus());
        assertEquals(
                NORMALIZED_EMAIL,
                emailEncryptionService.decrypt(createdUser.getEmailCiphertext()));
        assertNotEquals(NORMALIZED_EMAIL, createdUser.getEmailCiphertext());
        assertEquals(
                emailHmacService.computeEmailHmac(NORMALIZED_EMAIL),
                createdUser.getEmailHmac());
        assertTrue(passwordEncoder.matches(PASSWORD, createdUser.getPasswordHash()));
        verify(jdbcTemplate).execute(any(String.class));
    }

    @Test
    void secondExecutionDoesNotCreateAnotherAdmin() {
        AtomicBoolean adminExists = new AtomicBoolean(false);
        when(userRepository.existsByRole("ADMIN"))
                .thenAnswer(invocation -> adminExists.get());
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> {
                    adminExists.set(true);
                    return invocation.getArgument(0);
                });

        assertTrue(adminBootstrapService.createFirstAdmin(EMAIL, PASSWORD));
        assertFalse(adminBootstrapService.createFirstAdmin(
                "another.admin@example.invalid", PASSWORD));

        verify(userRepository).saveAndFlush(any(User.class));
    }

    @Test
    void existingAdminPreventsCreation() {
        when(userRepository.existsByRole("ADMIN")).thenReturn(true);

        assertFalse(adminBootstrapService.createFirstAdmin(EMAIL, PASSWORD));

        verify(userRepository, never()).findByEmailHmac(any());
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void invalidPasswordDoesNotPersistAnAdmin() {
        when(userRepository.existsByRole("ADMIN")).thenReturn(false);

        assertThrows(
                PasswordComplexityException.class,
                () -> adminBootstrapService.createFirstAdmin(EMAIL, "weak"));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void acquiresTheTransactionScopedLockBeforeCheckingForAnAdmin() {
        when(userRepository.existsByRole("ADMIN")).thenReturn(true);

        adminBootstrapService.createFirstAdmin(EMAIL, PASSWORD);

        ArgumentCaptor<String> lockSql = ArgumentCaptor.forClass(String.class);
        InOrder inOrder = inOrder(jdbcTemplate, userRepository);
        inOrder.verify(jdbcTemplate).execute(lockSql.capture());
        inOrder.verify(userRepository).existsByRole("ADMIN");
        assertTrue(lockSql.getValue().contains("pg_advisory_xact_lock"));
    }

    @Test
    void bootstrapCreationIsTransactional() throws Exception {
        Transactional transactional = AdminBootstrapService.class
                .getMethod("createFirstAdmin", String.class, String.class)
                .getAnnotation(Transactional.class);

        assertTrue(transactional != null);
    }
}
