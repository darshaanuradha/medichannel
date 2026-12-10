package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record UpdateAppointmentStatusRequest(
        @NotNull(message = "Appointment status is required")
        @Pattern(
                regexp = "IN_CONSULTATION|COMPLETED|NO_SHOW",
                message = "Status is not a doctor appointment action")
        String status) {
}
