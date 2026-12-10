package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.AdminAccountPageResponse;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

/** AD-02: account listing, activation/deactivation and safeguards. */
class AdminAccountLifecycleServiceTest {

    private static final Long ACTING_ADMIN_ID = 1L;

    private UserRepository userRepository;
    private JdbcTemplate jdbcTemplate;
    private AdminAccountService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        service = new AdminAccountService(mock(UserCreationService.class), userRepository, jdbcTemplate);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    // ---- listing ----

    @Test
    void listWithoutFiltersPagesAllAccountsSortedByIdAndExposesNoSensitiveFields() {
        User doctor = user(10L, "DOCTOR", true);
        doctor.setEmailCiphertext("synthetic-ciphertext");
        doctor.setEmailHmac("synthetic-hmac");
        doctor.setPasswordHash("synthetic-hash");
        when(userRepository.findAll(any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(
                        List.of(doctor), invocation.getArgument(0), 41));

        AdminAccountPageResponse response = service.listAccounts(2, 20, null, null);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(userRepository).findAll(pageable.capture());
        assertEquals(2, pageable.getValue().getPageNumber());
        assertEquals(20, pageable.getValue().getPageSize());
        assertEquals(Sort.by(Sort.Direction.ASC, "id"), pageable.getValue().getSort());

        assertEquals(List.of(new AdminAccountResponse("10", "DOCTOR", true)), response.items());
        assertEquals(2, response.page());
        assertEquals(20, response.size());
        assertEquals(41, response.totalElements());
        assertEquals(3, response.totalPages());
        String serialized = response.toString();
        assertFalse(serialized.contains("synthetic-ciphertext"));
        assertFalse(serialized.contains("synthetic-hmac"));
        assertFalse(serialized.contains("synthetic-hash"));
    }

    @Test
    void roleAndActiveFiltersUseMatchingQuery() {
        when(userRepository.findByRoleAndActive(anyString(), any(Boolean.class), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(userRepository.findByRole(anyString(), any(Pageable.class))).thenReturn(Page.empty());
        when(userRepository.findByActive(any(Boolean.class), any(Pageable.class))).thenReturn(Page.empty());

        service.listAccounts(0, 20, "MANAGER", false);
        service.listAccounts(0, 20, "DOCTOR", null);
        service.listAccounts(0, 20, null, true);

        verify(userRepository).findByRoleAndActive(any(), any(Boolean.class), any(Pageable.class));
        verify(userRepository).findByRole(any(), any(Pageable.class));
        verify(userRepository).findByActive(any(Boolean.class), any(Pageable.class));
        verify(userRepository, never()).findAll(any(Pageable.class));
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101"})
    void invalidPagingIsRejected(int page, int size) {
        assertThrows(
                AdminAccountService.InvalidAccountQueryException.class,
                () -> service.listAccounts(page, size, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"doctor", "GUEST", ""})
    void unknownRoleFilterIsRejected(String role) {
        assertThrows(
                AdminAccountService.InvalidAccountQueryException.class,
                () -> service.listAccounts(0, 20, role, null));
    }

    // ---- activation / deactivation ----

    @Test
    void deactivatesStaffAccount() {
        User doctor = user(10L, "DOCTOR", true);
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(doctor));

        AdminAccountResponse response = service.setAccountActive(ACTING_ADMIN_ID, 10L, false);

        assertFalse(response.active());
        assertFalse(doctor.isActive());
        verify(userRepository).saveAndFlush(doctor);
    }

    @Test
    void activatesInactiveAccount() {
        User manager = user(11L, "MANAGER", false);
        when(userRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(manager));

        AdminAccountResponse response = service.setAccountActive(ACTING_ADMIN_ID, 11L, true);

        assertTrue(response.active());
        verify(userRepository).saveAndFlush(manager);
    }

    @Test
    void unchangedStatusIsIdempotentAndDoesNotWrite() {
        User doctor = user(10L, "DOCTOR", true);
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(doctor));

        assertTrue(service.setAccountActive(ACTING_ADMIN_ID, 10L, true).active());

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void adminCannotDeactivateOwnAccount() {
        when(userRepository.findByIdForUpdate(ACTING_ADMIN_ID))
                .thenReturn(Optional.of(user(ACTING_ADMIN_ID, "ADMIN", true)));
        when(userRepository.countByRoleAndActive("ADMIN", true)).thenReturn(5L);

        assertThrows(
                AdminAccountService.AccountStatusChangeNotAllowedException.class,
                () -> service.setAccountActive(ACTING_ADMIN_ID, ACTING_ADMIN_ID, false));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void lastActiveAdminCannotBeDeactivated() {
        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(user(2L, "ADMIN", true)));
        when(userRepository.countByRoleAndActive("ADMIN", true)).thenReturn(1L);

        assertThrows(
                AdminAccountService.AccountStatusChangeNotAllowedException.class,
                () -> service.setAccountActive(ACTING_ADMIN_ID, 2L, false));

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void anotherAdminCanBeDeactivatedWhenOthersRemain() {
        User otherAdmin = user(2L, "ADMIN", true);
        when(userRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(otherAdmin));
        when(userRepository.countByRoleAndActive("ADMIN", true)).thenReturn(2L);

        assertFalse(service.setAccountActive(ACTING_ADMIN_ID, 2L, false).active());
    }

    @Test
    void unknownAccountIsNotFound() {
        when(userRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThrows(
                AdminAccountService.AccountNotFoundException.class,
                () -> service.setAccountActive(ACTING_ADMIN_ID, 99L, false));
    }

    @Test
    void statusChangeLocksBeforeReadingAccount() {
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(user(10L, "DOCTOR", true)));

        service.setAccountActive(ACTING_ADMIN_ID, 10L, false);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(jdbcTemplate, userRepository);
        order.verify(jdbcTemplate).execute(sql.capture());
        order.verify(userRepository).findByIdForUpdate(10L);
        assertTrue(sql.getValue().contains("pg_advisory_xact_lock"));
    }

    private static User user(Long id, String role, boolean active) {
        User user = new User();
        user.setRole(role);
        user.setActive(active);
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
