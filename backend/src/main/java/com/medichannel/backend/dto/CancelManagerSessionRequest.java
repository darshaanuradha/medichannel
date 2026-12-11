package com.medichannel.backend.dto;

import jakarta.validation.constraints.Size;

public record CancelManagerSessionRequest(
        @Size(max = 500, message = "Cancellation reason must not exceed 500 characters")
        String cancelledReason) {

    public CancelManagerSessionRequest {
        if (cancelledReason != null) {
            String trimmed = cancelledReason.trim();
            cancelledReason = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
