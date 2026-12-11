package com.medichannel.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateCustomerFeedbackRequest(
        @NotNull(message = "Appointment ID is required")
        @Positive(message = "Appointment ID must be positive")
        Long appointmentId,
        @NotNull(message = "Rating is required")
        @Min(value = 1, message = "Rating must be between 1 and 5")
        @Max(value = 5, message = "Rating must be between 1 and 5")
        Integer rating,
        @Size(max = 1000, message = "Comment must be at most 1000 characters")
        String comment) {

    public CreateCustomerFeedbackRequest {
        if (comment != null) {
            String trimmed = comment.trim();
            comment = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
