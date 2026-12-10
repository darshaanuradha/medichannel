package com.medichannel.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateFeedbackRequest(
        @NotNull(message = "Rating is required")
        @Min(value = 1, message = "Rating must be between 1 and 5")
        @Max(value = 5, message = "Rating must be between 1 and 5")
        Integer rating,
        @Size(max = 1000, message = "Comment must be at most 1000 characters")
        String comment) {

    public CreateFeedbackRequest {
        if (comment != null) {
            String trimmed = comment.trim();
            comment = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
