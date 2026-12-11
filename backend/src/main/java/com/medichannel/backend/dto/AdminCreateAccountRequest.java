package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * ADMIN request to provision a staff account (FR-020).
 * The role is validated server-side against an allow-list; only DOCTOR and MANAGER are accepted.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AdminCreateAccountRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        String email,
        @NotBlank(message = "Password is required")
        String password,
        @NotBlank(message = "Role is required")
        String role,
        @Size(max = 120, message = "Full name must be at most 120 characters")
        String displayName) {

    public AdminCreateAccountRequest(String email, String password, String role) {
        this(email, password, role, null);
    }

    public AdminCreateAccountRequest {
        if (email != null) {
            email = email.trim();
        }
        if (displayName != null) {
            displayName = displayName.trim();
            if (displayName.isEmpty()) {
                displayName = null;
            }
        }
    }

    @Override
    public String toString() {
        return "AdminCreateAccountRequest[role=" + role + "]";
    }
}
