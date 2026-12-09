package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateWalkInAppointmentRequest(
        @NotNull(message = "Session ID is required")
        @Positive(message = "Session ID must be positive")
        Long sessionId,
        @NotNull(message = "Patient user ID is required")
        @Positive(message = "Patient user ID must be positive")
        Long patientUserId,
        @Size(max = 500, message = "Reason for visit must not exceed 500 characters")
        String reason) {

    public CreateWalkInAppointmentRequest {
        if (reason != null) {
            String trimmed = reason.trim();
            reason = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
