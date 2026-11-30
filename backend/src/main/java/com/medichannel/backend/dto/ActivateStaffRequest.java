package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ActivateStaffRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        String email,
        @NotBlank(message = "Activation code is required")
        @Size(max = 43, message = "Invalid activation code")
        String activationCode,
        @NotBlank(message = "Password is required")
        String password) {

    public ActivateStaffRequest {
        if (email != null) {
            email = email.trim();
        }
    }
}
