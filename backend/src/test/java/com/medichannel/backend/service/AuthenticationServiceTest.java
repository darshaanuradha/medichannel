package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.AuthenticationResult;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
    private JwtService jwtService;
    private AuthenticationService authenticationService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        emailHmacService = mock(EmailHmacService.class);
        jwtService = mock(JwtService.class);
        when(passwordEncoder.encode(any(CharSequence.class))).thenReturn(DUMMY_PASSWORD_HASH);
        when(emailHmacService.computeEmailHmac(EMAIL)).thenReturn(EMAIL_HMAC);
        authenticationService = new AuthenticationService(
                userRepository, passwordEncoder, emailHmacService, jwtService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"})
    void authenticatesCanonicalRoleAndReturnsOnlyJwt(String role) {
        User user = user(true, false, role);
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);
        when(jwtService.generateToken("42", role)).thenReturn("synthetic.jwt");

        assertEquals(
                new AuthenticationResult("synthetic.jwt"),
                authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        verify(emailHmacService).computeEmailHmac(EMAIL);
        verify(userRepository).findByEmailHmac(EMAIL_HMAC);
        verify(passwordEncoder).matches(PASSWORD, STORED_PASSWORD_HASH);
        verify(jwtService).generateToken("42", role);
        verify(passwordEncoder, never()).encode(PASSWORD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "patient", "doctor", "staff", "UNRECOGNIZED"})
    void rejectsLegacyAndUnknownRolesWithoutIssuingToken(String role) {
        User user = user(true, false, role);
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();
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
        User user = user(true, false, "CUSTOMER");
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(false);

        assertInvalidCredentials();
    }

    @Test
    void rejectsInactiveAccountUsingGenericError() {
        User user = user(false, false, "CUSTOMER");
        when(userRepository.findByEmailHmac(EMAIL_HMAC)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, STORED_PASSWORD_HASH)).thenReturn(true);

        assertInvalidCredentials();
    }

    @Test
    void rejectsLockedAccountUsingGenericError() {
        User user = user(true, true, "CUSTOMER");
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

    private User user(boolean active, boolean locked, String role) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(42L);
        when(user.getPasswordHash()).thenReturn(STORED_PASSWORD_HASH);
        when(user.isActive()).thenReturn(active);
        when(user.isLocked()).thenReturn(locked);
        when(user.getRole()).thenReturn(role);
        return user;
    }

    private void assertInvalidCredentials() {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(INVALID_CREDENTIALS_MESSAGE, exception.getMessage());
        verify(jwtService, never()).generateToken(any(String.class), any(String.class));
    }
}
