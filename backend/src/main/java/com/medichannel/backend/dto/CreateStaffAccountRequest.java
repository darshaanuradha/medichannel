package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CreateStaffAccountRequest(
        @NotBlank(message = "Display name is required")
        @Size(max = 200, message = "Display name must be at most 200 characters")
        String displayName,
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 254, message = "Email address must be at most 254 characters")
        String email,
        @NotNull(message = "Role is required")
        StaffAccountRole role) {

    public CreateStaffAccountRequest {
        if (displayName != null) {
            displayName = displayName.trim();
        }
        if (email != null) {
            email = email.trim();
        }
    }
}
