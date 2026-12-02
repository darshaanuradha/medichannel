package com.medichannel.backend.service;

import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.entity.User;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * AD-01 (proposed — pending TL-01/TL-02 approval): ADMIN provisioning of staff accounts.
 * Reuses the shared {@link UserCreationService} for normalization, email encryption/HMAC,
 * password complexity, BCrypt hashing and duplicate detection. Never logs credentials.
 */
@Service
public class AdminAccountService {

    private static final Set<String> PROVISIONABLE_ROLES = Set.of("DOCTOR", "MANAGER");

    private final UserCreationService userCreationService;

    public AdminAccountService(UserCreationService userCreationService) {
        this.userCreationService = Objects.requireNonNull(userCreationService);
    }

    public AdminAccountResponse createStaffAccount(String email, String password, String role) {
        if (role == null || !PROVISIONABLE_ROLES.contains(role)) {
            throw new InvalidStaffRoleException();
        }

        User user = userCreationService.createUser(email, password, role);
        return new AdminAccountResponse(String.valueOf(user.getId()), user.getRole(), user.isActive());
    }

    public static final class InvalidStaffRoleException extends RuntimeException {

        public InvalidStaffRoleException() {
            super("Role is not provisionable by ADMIN");
        }
    }
}
