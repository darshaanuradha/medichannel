package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record BookAppointmentRequest(
        @NotNull(message = "Session ID is required")
        @Positive(message = "Session ID must be positive")
        Long sessionId,
        @NotBlank(message = "Reason for visit is required")
        @Size(min = 3, max = 500, message = "Reason for visit must be between 3 and 500 characters")
        String reason) {

    public BookAppointmentRequest {
        if (reason != null) {
            reason = reason.trim();
        }
    }
}
