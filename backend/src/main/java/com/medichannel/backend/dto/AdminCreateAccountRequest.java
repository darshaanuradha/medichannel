package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * AD-01 (proposed — pending TL-01 approval): ADMIN request to provision a staff account.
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
        String role) {

    public AdminCreateAccountRequest {
        if (email != null) {
            email = email.trim();
        }
    }

    @Override
    public String toString() {
        return "AdminCreateAccountRequest[role=" + role + "]";
    }
}
