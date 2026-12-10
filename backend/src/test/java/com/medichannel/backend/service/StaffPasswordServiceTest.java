package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.AdminPasswordResetResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** AD-03: ADMIN password reset, temporary-password expiry and first-login change. */
class StaffPasswordServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    private static final OffsetDateTime NOW_OFFSET = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC);
    private static final String EMAIL = "synthetic.doctor@example.invalid";
    private static final String HMAC = "synthetic-hmac";
    private static final String NEW_PASSWORD = "Synthetic-New-Password2";

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private StaffPasswordService service;
    private AdminAuditWriter auditWriter;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        auditWriter = mock(AdminAuditWriter.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        EmailHmacService emailHmacService = mock(EmailHmacService.class);
        when(emailHmacService.computeEmailHmac(EMAIL)).thenReturn(HMAC);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service = new StaffPasswordService(
                userRepository, passwordEncoder, emailHmacService, auditWriter, new SecureRandom(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ---- reset ----

    @ParameterizedTest
    @ValueSource(strings = {"DOCTOR", "MANAGER"})
    void resetStoresOnlyBcryptAndRequiresChange(String role) {
        User user = user(10L, role);
        user.setPasswordHash(passwordEncoder.encode("Old-Password-1"));
        user.setLocked(true);
        user.setFailedLoginAttempts(5);
        user.setLockedUntil(NOW_OFFSET.plusMinutes(10));
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(user));

        AdminPasswordResetResponse response = service.resetStaffPassword(1L, 10L);

        String temporary = response.temporaryPassword();
        assertEquals("10", response.userId());
        assertEquals(role, response.role());
        assertEquals(NOW_OFFSET.plus(StaffPasswordService.TEMPORARY_PASSWORD_LIFETIME), response.expiresAt());
        assertNotEquals(temporary, user.getPasswordHash());
        assertTrue(user.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches(temporary, user.getPasswordHash()));
        assertFalse(passwordEncoder.matches("Old-Password-1", user.getPasswordHash()));
        assertTrue(user.isMustChangePassword());
        assertEquals(response.expiresAt(), user.getTemporaryPasswordExpiresAt());
        assertFalse(user.isLocked());
        assertEquals(0, user.getFailedLoginAttempts());
        assertFalse(response.toString().contains(temporary));
        verify(auditWriter).recordUserEvent(1L, AdminAuditAction.STAFF_PASSWORD_RESET, 10L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "CUSTOMER"})
    void resetRefusesNonStaffRoles(String role) {
        User user = user(10L, role);
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(user));

        assertThrows(StaffPasswordService.PasswordResetNotAllowedException.class,
                () -> service.resetStaffPassword(1L, 10L));
        verify(userRepository, never()).saveAndFlush(any());
        verify(auditWriter, never()).recordUserEvent(any(), any(), any());
    }

    @Test
    void resetRefusesSelfAndUnknownAccounts() {
        assertThrows(StaffPasswordService.PasswordResetNotAllowedException.class,
                () -> service.resetStaffPassword(7L, 7L));
        when(userRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());
        assertThrows(AdminAccountService.AccountNotFoundException.class,
                () -> service.resetStaffPassword(1L, 99L));
        verify(userRepository, never()).saveAndFlush(any());
        verify(auditWriter, never()).recordUserEvent(any(), any(), any());
    }

    @Test
    void temporaryPasswordsAreRandomAndMeetThePolicy() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String password = service.generateTemporaryPassword();
            assertEquals(16, password.length());
            UserCreationService.validatePasswordComplexity(password);
            seen.add(password);
        }
        assertEquals(200, seen.size());
    }

    // ---- first-login change ----

    @Test
    void firstLoginChangeReplacesTemporaryPasswordAndClearsState() {
        User user = resetUser("Synthetic-Temp-1!", NOW_OFFSET.plusHours(1));

        service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", NEW_PASSWORD);

        assertTrue(passwordEncoder.matches(NEW_PASSWORD, user.getPasswordHash()));
        assertFalse(user.isMustChangePassword());
        assertNull(user.getTemporaryPasswordExpiresAt());
        assertEquals(0, user.getFailedLoginAttempts());
        verify(auditWriter).recordUserEvent(10L, AdminAuditAction.FIRST_LOGIN_PASSWORD_CHANGED, 10L);
    }

    @Test
    void wrongTemporaryPasswordCountsTowardsLockout() {
        User user = resetUser("Synthetic-Temp-1!", NOW_OFFSET.plusHours(1));

        for (int attempt = 1; attempt <= 5; attempt++) {
            assertThrows(BadCredentialsException.class,
                    () -> service.completeFirstLoginChange(EMAIL, "Wrong-Temp-1!", NEW_PASSWORD));
        }

        assertTrue(user.isLocked());
        assertEquals(NOW_OFFSET.plusMinutes(15), user.getLockedUntil());
        // Even the right temporary password is refused while locked.
        assertThrows(BadCredentialsException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", NEW_PASSWORD));
        assertTrue(user.isMustChangePassword());
        verify(auditWriter, never()).recordUserEvent(any(), any(), any());
    }

    @Test
    void expiredTemporaryPasswordIsRefused() {
        User user = resetUser("Synthetic-Temp-1!", NOW_OFFSET.minusSeconds(1));

        assertThrows(BadCredentialsException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", NEW_PASSWORD));
        assertTrue(user.isMustChangePassword());
        verify(auditWriter, never()).recordUserEvent(any(), any(), any());
    }

    @Test
    void temporaryPasswordCannotBeReusedAfterChange() {
        resetUser("Synthetic-Temp-1!", NOW_OFFSET.plusHours(1));
        service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", NEW_PASSWORD);

        assertThrows(BadCredentialsException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", "Another-Password3"));
    }

    @Test
    void endpointRefusesAccountsWithoutPendingChangeInactiveOrUnknown() {
        User normal = user(10L, "DOCTOR");
        normal.setPasswordHash(passwordEncoder.encode("Synthetic-Temp-1!"));
        when(userRepository.findByEmailHmacForUpdate(HMAC)).thenReturn(Optional.of(normal));
        assertThrows(BadCredentialsException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", NEW_PASSWORD));

        User inactive = resetUser("Synthetic-Temp-1!", NOW_OFFSET.plusHours(1));
        inactive.setAccountStatus(AccountStatus.DEACTIVATED);
        assertThrows(BadCredentialsException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", NEW_PASSWORD));

        when(userRepository.findByEmailHmacForUpdate(HMAC)).thenReturn(Optional.empty());
        assertThrows(BadCredentialsException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", NEW_PASSWORD));
    }

    @Test
    void weakOrReusedNewPasswordIsRejectedWithoutChangingState() {
        User user = resetUser("Synthetic-Temp-1!", NOW_OFFSET.plusHours(1));
        String hashBefore = user.getPasswordHash();

        assertThrows(PasswordComplexityException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", "weak"));
        assertThrows(StaffPasswordService.NewPasswordReusedException.class,
                () -> service.completeFirstLoginChange(EMAIL, "Synthetic-Temp-1!", "Synthetic-Temp-1!"));

        assertEquals(hashBefore, user.getPasswordHash());
        assertTrue(user.isMustChangePassword());
        verify(auditWriter, never()).recordUserEvent(any(), any(), any());
    }

    @Test
    void expiryHelperOnlyAppliesToPendingChanges() {
        User user = user(10L, "DOCTOR");
        assertFalse(StaffPasswordService.isTemporaryPasswordExpired(user, NOW_OFFSET));
        user.setMustChangePassword(true);
        user.setTemporaryPasswordExpiresAt(NOW_OFFSET);
        assertTrue(StaffPasswordService.isTemporaryPasswordExpired(user, NOW_OFFSET));
        user.setTemporaryPasswordExpiresAt(NOW_OFFSET.plusSeconds(1));
        assertFalse(StaffPasswordService.isTemporaryPasswordExpired(user, NOW_OFFSET));
    }

    private User resetUser(String temporaryPassword, OffsetDateTime expiresAt) {
        User user = user(10L, "DOCTOR");
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        user.setMustChangePassword(true);
        user.setTemporaryPasswordExpiresAt(expiresAt);
        when(userRepository.findByEmailHmacForUpdate(HMAC)).thenReturn(Optional.of(user));
        return user;
    }

    private static User user(Long id, String role) {
        User user = new User();
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);
        try {
            Field field = User.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(user, id);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
        return user;
    }
}
