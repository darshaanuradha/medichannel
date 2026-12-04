package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record BookAppointmentRequest(
        @NotNull(message = "Session ID is required")
        @Positive(message = "Session ID must be positive")
        Long sessionId) {
}
