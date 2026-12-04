package com.medichannel.backend.controller;

import static org.mockito.Mockito.when;

import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import java.util.Optional;

/**
 * Since 1271476 the JWT filter re-reads each caller's role and status from the database, so a
 * token's subject must belong to an ACTIVE user with the same role. Each test role gets its own
 * user id; ADMIN stays id 1, which the account tests use as the acting admin.
 */
final class TestCallers {

    private TestCallers() {
    }

    static long userIdFor(String role) {
        return switch (role) {
            case "ADMIN" -> 1L;
            case "CUSTOMER" -> 2L;
            case "DOCTOR" -> 3L;
            case "MANAGER" -> 4L;
            default -> throw new IllegalArgumentException("Unknown test role");
        };
    }

    static void stubActiveUser(UserRepository userRepository, String role) {
        when(userRepository.findAuthenticationViewById(userIdFor(role)))
                .thenReturn(Optional.of(new AuthenticatedUserView(role, AccountStatus.ACTIVE)));
    }
}
