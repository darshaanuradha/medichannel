package com.medichannel.backend.service;

import com.medichannel.backend.dto.AdminAccountPageResponse;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADMIN account administration (proposed — pending TL-01/TL-02 approval).
 * AD-01: staff provisioning. AD-02: account listing and activation lifecycle.
 * Never logs credentials and never returns email, hash, HMAC or ciphertext fields.
 */
@Service
public class AdminAccountService {

    public static final int MAX_PAGE_SIZE = 100;

    private static final String ADMIN_ROLE = "ADMIN";
    private static final Set<String> PROVISIONABLE_ROLES = Set.of("DOCTOR", "MANAGER");
    private static final Set<String> KNOWN_ROLES = Set.of("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER");
    // Serializes ADMIN status changes so two concurrent requests cannot remove the last active ADMIN.
    private static final String ACCOUNT_STATUS_LOCK_SQL =
            "SELECT pg_advisory_xact_lock(1296255041, 1096040275)";

    private final UserCreationService userCreationService;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;

    public AdminAccountService(
            UserCreationService userCreationService,
            UserRepository userRepository,
            JdbcTemplate jdbcTemplate) {
        this.userCreationService = Objects.requireNonNull(userCreationService);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    // ---- AD-01 ----

    public AdminAccountResponse createStaffAccount(String email, String password, String role) {
        if (role == null || !PROVISIONABLE_ROLES.contains(role)) {
            throw new InvalidStaffRoleException();
        }

        User user = userCreationService.createUser(email, password, role);
        return toResponse(user);
    }

    // ---- AD-02 ----

    @Transactional(readOnly = true)
    public AdminAccountPageResponse listAccounts(int page, int size, String role, Boolean active) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidAccountQueryException();
        }
        if (role != null && !KNOWN_ROLES.contains(role)) {
            throw new InvalidAccountQueryException();
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
        Page<User> result;
        if (role != null && active != null) {
            result = userRepository.findByRoleAndActive(role, active, pageable);
        } else if (role != null) {
            result = userRepository.findByRole(role, pageable);
        } else if (active != null) {
            result = userRepository.findByActive(active, pageable);
        } else {
            result = userRepository.findAll(pageable);
        }

        return new AdminAccountPageResponse(
                result.getContent().stream().map(AdminAccountService::toResponse).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional
    public AdminAccountResponse setAccountActive(Long actingAdminId, Long targetUserId, boolean active) {
        Objects.requireNonNull(actingAdminId, "Acting admin id must not be null");
        if (targetUserId == null) {
            throw new AccountNotFoundException();
        }

        jdbcTemplate.execute(ACCOUNT_STATUS_LOCK_SQL);
        User user = userRepository.findByIdForUpdate(targetUserId)
                .orElseThrow(AccountNotFoundException::new);

        if (!active) {
            if (actingAdminId.equals(targetUserId)) {
                throw new AccountStatusChangeNotAllowedException();
            }
            if (ADMIN_ROLE.equals(user.getRole())
                    && user.isActive()
                    && userRepository.countByRoleAndActive(ADMIN_ROLE, true) <= 1) {
                throw new AccountStatusChangeNotAllowedException();
            }
        }

        if (user.isActive() != active) {
            user.setActive(active);
            user = userRepository.saveAndFlush(user);
        }
        return toResponse(user);
    }

    private static AdminAccountResponse toResponse(User user) {
        return new AdminAccountResponse(String.valueOf(user.getId()), user.getRole(), user.isActive());
    }

    public static final class InvalidStaffRoleException extends RuntimeException {

        public InvalidStaffRoleException() {
            super("Role is not provisionable by ADMIN");
        }
    }

    public static final class InvalidAccountQueryException extends RuntimeException {

        public InvalidAccountQueryException() {
            super("Invalid account query");
        }
    }

    public static final class AccountNotFoundException extends RuntimeException {

        public AccountNotFoundException() {
            super("Account not found");
        }
    }

    public static final class AccountStatusChangeNotAllowedException extends RuntimeException {

        public AccountStatusChangeNotAllowedException() {
            super("Account status change is not allowed");
        }
    }
}
