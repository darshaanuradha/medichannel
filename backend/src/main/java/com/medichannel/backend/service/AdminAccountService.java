package com.medichannel.backend.service;

import com.medichannel.backend.dto.AdminAccountPageResponse;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADMIN account administration (FR-020).
 * Supports staff provisioning (with mandatory first-login password change),
 * account listing/searching, activation/deactivation, and lockout unlock.
 * Never logs credentials and never returns email, hash, HMAC or ciphertext fields.
 */
@Service
public class AdminAccountService {

    public static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_SEARCH_LENGTH = 120;
    private static final Duration INITIAL_PASSWORD_TTL = Duration.ofHours(24);

    private static final String ADMIN_ROLE = "ADMIN";
    private static final Set<String> PROVISIONABLE_ROLES = Set.of("DOCTOR", "MANAGER");
    private static final Set<String> KNOWN_ROLES = Set.of("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER");
    // Serializes ADMIN status changes so two concurrent requests cannot remove the last active ADMIN.
    private static final String ACCOUNT_STATUS_LOCK_SQL =
            "SELECT pg_advisory_xact_lock(1296255041, 1096040275)";

    private final UserCreationService userCreationService;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;
    private final AdminAuditWriter auditWriter;
    private final EmailHmacService emailHmacService;
    private final EmailEncryptionService emailEncryptionService;
    private final Clock clock;

    public AdminAccountService(
            UserCreationService userCreationService,
            UserRepository userRepository,
            JdbcTemplate jdbcTemplate,
            AdminAuditWriter auditWriter) {
        this(userCreationService, userRepository, jdbcTemplate, auditWriter, null, null, Clock.systemUTC());
    }

    @Autowired
    public AdminAccountService(
            UserCreationService userCreationService,
            UserRepository userRepository,
            JdbcTemplate jdbcTemplate,
            AdminAuditWriter auditWriter,
            ObjectProvider<EmailHmacService> emailHmacServiceProvider,
            ObjectProvider<EmailEncryptionService> emailEncryptionServiceProvider) {
        this(
                userCreationService,
                userRepository,
                jdbcTemplate,
                auditWriter,
                emailHmacServiceProvider == null ? null : emailHmacServiceProvider.getIfAvailable(),
                emailEncryptionServiceProvider == null ? null : emailEncryptionServiceProvider.getIfAvailable(),
                Clock.systemUTC());
    }

    AdminAccountService(
            UserCreationService userCreationService,
            UserRepository userRepository,
            JdbcTemplate jdbcTemplate,
            AdminAuditWriter auditWriter,
            EmailHmacService emailHmacService,
            EmailEncryptionService emailEncryptionService,
            Clock clock) {
        this.userCreationService = Objects.requireNonNull(userCreationService);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.auditWriter = Objects.requireNonNull(auditWriter);
        this.emailHmacService = emailHmacService;
        this.emailEncryptionService = emailEncryptionService;
        this.clock = Objects.requireNonNull(clock);
    }

    // ---- AD-01 ----

    @Transactional
    public AdminAccountResponse createStaffAccount(
            Long actingAdminId, String email, String password, String role) {
        Objects.requireNonNull(actingAdminId, "Acting admin id must not be null");
        if (role == null || !PROVISIONABLE_ROLES.contains(role)) {
            throw new InvalidStaffRoleException();
        }

        User user = userCreationService.createUser(email, password, role);
        // FR-020: Admin-issued initial staff passwords must be changed at first login.
        OffsetDateTime now = OffsetDateTime.now(clock);
        user.setMustChangePassword(true);
        user.setTemporaryPasswordExpiresAt(now.plus(INITIAL_PASSWORD_TTL));
        user.setUpdatedAt(now);
        // AD-04: the event commits or rolls back with the new account.
        auditWriter.recordUserEvent(actingAdminId, AdminAuditAction.STAFF_ACCOUNT_CREATED, user.getId());
        return toResponse(user);
    }

    // ---- AD-02 ----

    @Transactional(readOnly = true)
    public AdminAccountPageResponse listAccounts(int page, int size, String role, Boolean active) {
        return listAccounts(page, size, role, active, null);
    }

    @Transactional(readOnly = true)
    public AdminAccountPageResponse listAccounts(
            int page, int size, String role, Boolean active, String search) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidAccountQueryException();
        }
        if (role != null && !KNOWN_ROLES.contains(role)) {
            throw new InvalidAccountQueryException();
        }
        String normalizedSearch = normalizeSearch(search);
        if (normalizedSearch != null) {
            return searchAccounts(page, size, role, active, normalizedSearch);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
        Page<User> result;
        if (role != null && active != null) {
            result = active
                    ? userRepository.findByRoleAndAccountStatus(role, AccountStatus.ACTIVE, pageable)
                    : userRepository.findByRoleAndAccountStatusNot(role, AccountStatus.ACTIVE, pageable);
        } else if (role != null) {
            result = userRepository.findByRole(role, pageable);
        } else if (active != null) {
            result = active
                    ? userRepository.findByAccountStatus(AccountStatus.ACTIVE, pageable)
                    : userRepository.findByAccountStatusNot(AccountStatus.ACTIVE, pageable);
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

    private AdminAccountPageResponse searchAccounts(
            int page, int size, String role, Boolean active, String query) {
        String idCandidate = query.startsWith("#") ? query.substring(1).trim() : query;
        if (idCandidate.matches("^[1-9]\\d{0,18}$")) {
            long targetId = Long.parseLong(idCandidate);
            Optional<User> found = userRepository.findById(targetId)
                    .filter(u -> matchesFilters(u, role, active));
            return pageFromList(found.map(List::of).orElse(List.of()), page, size);
        }

        if (query.contains("@") && emailHmacService != null) {
            try {
                String hmac = emailHmacService.computeEmailHmac(query);
                Optional<User> found = userRepository.findByEmailHmac(hmac)
                        .filter(u -> matchesFilters(u, role, active));
                if (found.isPresent()) {
                    return pageFromList(List.of(found.get()), page, size);
                }
            } catch (IllegalArgumentException ignored) {
                // Fall through to partial match when input is a partial email fragment
            }
        }

        String lowerQuery = query.toLowerCase(Locale.ROOT);
        List<User> matched = userRepository.findAll(Sort.by(Sort.Direction.ASC, "id")).stream()
                .filter(u -> matchesFilters(u, role, active))
                .filter(u -> matchesSearchText(u, lowerQuery))
                .toList();
        return pageFromList(matched, page, size);
    }

    private boolean matchesFilters(User user, String role, Boolean active) {
        if (role != null && !role.equals(user.getRole())) {
            return false;
        }
        if (active != null && isActive(user) != active) {
            return false;
        }
        return true;
    }

    private boolean matchesSearchText(User user, String lowerQuery) {
        if (user.getId() != null && String.valueOf(user.getId()).contains(lowerQuery)) {
            return true;
        }
        if (user.getRole() != null && user.getRole().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
            return true;
        }
        if (emailEncryptionService != null && user.getEmailCiphertext() != null) {
            try {
                String email = emailEncryptionService.decrypt(user.getEmailCiphertext());
                if (email != null && email.toLowerCase(Locale.ROOT).contains(lowerQuery)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // Ignore legacy/corrupt ciphertext during search
            }
        }
        return false;
    }

    private static AdminAccountPageResponse pageFromList(List<User> matched, int page, int size) {
        long total = matched.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int fromIndex = page * size;
        List<AdminAccountResponse> items = fromIndex >= matched.size()
                ? List.of()
                : matched.subList(fromIndex, Math.min(fromIndex + size, matched.size())).stream()
                        .map(AdminAccountService::toResponse)
                        .toList();
        return new AdminAccountPageResponse(items, page, size, total, totalPages);
    }

    private static String normalizeSearch(String search) {
        if (search == null) {
            return null;
        }
        String trimmed = search.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_SEARCH_LENGTH) {
            throw new InvalidAccountQueryException();
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) {
                throw new InvalidAccountQueryException();
            }
        }
        return trimmed;
    }

    @Transactional
    public AdminAccountResponse unlockAccount(Long actingAdminId, Long targetUserId) {
        Objects.requireNonNull(actingAdminId, "Acting admin id must not be null");
        if (targetUserId == null) {
            throw new AccountNotFoundException();
        }
        User user = userRepository.findByIdForUpdate(targetUserId)
                .orElseThrow(AccountNotFoundException::new);
        user.setLocked(false);
        user.setLockedUntil(null);
        user.setFailedLoginAttempts(0);
        user.setUpdatedAt(OffsetDateTime.now(clock));
        user = userRepository.saveAndFlush(user);
        auditWriter.recordUserEvent(actingAdminId, AdminAuditAction.ACCOUNT_UNLOCKED, user.getId());
        return toResponse(user);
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

        // A staff account still waiting for its activation code must finish that flow; ADMIN
        // cannot switch it on (or off) here.
        if (user.getAccountStatus() == AccountStatus.PENDING_ACTIVATION) {
            throw new AccountStatusChangeNotAllowedException();
        }
        if (!active) {
            if (actingAdminId.equals(targetUserId)) {
                throw new AccountStatusChangeNotAllowedException();
            }
            if (ADMIN_ROLE.equals(user.getRole())
                    && isActive(user)
                    && userRepository.countByRoleAndAccountStatus(ADMIN_ROLE, AccountStatus.ACTIVE) <= 1) {
                throw new AccountStatusChangeNotAllowedException();
            }
        }

        if (isActive(user) != active) {
            user.setAccountStatus(active ? AccountStatus.ACTIVE : AccountStatus.DEACTIVATED);
            user.setUpdatedAt(OffsetDateTime.now(clock));
            user = userRepository.saveAndFlush(user);
            // AD-04: only a real change is recorded; repeating the same request writes nothing.
            auditWriter.recordUserEvent(
                    actingAdminId,
                    active ? AdminAuditAction.ACCOUNT_ACTIVATED : AdminAuditAction.ACCOUNT_DEACTIVATED,
                    user.getId());
        }
        return toResponse(user);
    }

    private static AdminAccountResponse toResponse(User user) {
        return new AdminAccountResponse(String.valueOf(user.getId()), user.getRole(), isActive(user));
    }

    private static boolean isActive(User user) {
        return user.getAccountStatus() == AccountStatus.ACTIVE;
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
