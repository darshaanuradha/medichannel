package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AppointmentBookingRequest(
        @NotNull(message = "Session is required")
        @Positive(message = "Session ID must be positive")
        Long sessionId,
        @NotBlank(message = "Reason for visit is required")
        @Size(
                min = 3,
                max = 500,
                message = "Reason for visit must be between 3 and 500 characters")
        String reason) {

    public AppointmentBookingRequest {
        if (reason != null) {
            reason = reason.trim();
        }
    }
}
