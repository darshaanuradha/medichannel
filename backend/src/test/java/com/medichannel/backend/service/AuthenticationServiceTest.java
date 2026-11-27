package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthenticationServiceTest {

    private static final String EMAIL = "synthetic.user@example.invalid";
    private static final String PASSWORD = "synthetic-password";
    private static final String EMAIL_HMAC = "synthetic-email-hmac";
    private static final String STORED_PASSWORD_HASH = "synthetic-bcrypt-hash";
    private static final String DUMMY_PASSWORD_HASH = "synthetic-dummy-bcrypt-hash";
    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private EmailHmacService emailHmacService;
    private AuthenticationService authenticationService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        emailHmacService = mock(EmailHmacService.class);
        when(passwordEncoder.encode(any(CharSequence.class))).thenReturn(DUMMY_PASSWORD_HASH);
        when(emailHmacService.computeEmailHmac(EMAIL)).thenReturn(EMAIL_HMAC);
        authenticationService = new AuthenticationService(
                userRepository, passwordEncoder, emailHmacService);
    }

    @Test
    void authenticatesActiveUnlockedUserAndReturnsOnlyIdentifier() {
        User user = user(true, false);
        when(user.getId()).thenReturn(42L);
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertEquals(42L, authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        verify(emailHmacService).computeEmailHmac(EMAIL);
        verify(userRepository).findByEmailHmac(EMAIL_HMAC);
        verify(passwordEncoder).matches(PASSWORD, STORED_PASSWORD_HASH);
        verify(passwordEncoder, never()).encode(PASSWORD);
    }

    @Test
    void rejectsUnknownAccountUsingGenericErrorAndDummyHashCheck() {
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.empty());
        when(passwordEncoder.matches(PASSWORD, DUMMY_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();

        verify(passwordEncoder).matches(PASSWORD, DUMMY_PASSWORD_HASH);
    }

    @Test
    void rejectsIncorrectPasswordUsingGenericError() {
        User user = user(true, false);
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();
    }

    @Test
    void rejectsInactiveAccountUsingGenericError() {
        User user = user(false, false);
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();
    }

    @Test
    void rejectsLockedAccountUsingGenericError() {
        User user = user(true, true);
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();
    }

    @Test
    void validatesEmailAndPasswordFields() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Set<String> invalidProperties = factory.getValidator()
                    .validate(new LoginRequest("not-an-email", ""))
                    .stream()
                    .map(violation -> violation.getPropertyPath().toString())
                    .collect(Collectors.toSet());

            assertEquals(Set.of("email", "password"), invalidProperties);
            assertEquals(
                    0,
                    factory.getValidator()
                            .validate(new LoginRequest("  synthetic.user@example.invalid  ", PASSWORD))
                            .size());
        }
    }

    private User user(boolean active, boolean locked) {
        User user = mock(User.class);
        when(user.getPasswordHash()).thenReturn(STORED_PASSWORD_HASH);
        when(user.isActive()).thenReturn(active);
        when(user.isLocked()).thenReturn(locked);
        return user;
    }

    private void assertInvalidCredentials() {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(INVALID_CREDENTIALS_MESSAGE, exception.getMessage());
    }
}
