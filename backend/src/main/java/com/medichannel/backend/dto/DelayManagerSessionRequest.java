package com.medichannel.backend.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DelayManagerSessionRequest(
        @NotNull(message = "Delay minutes is required")
        @Min(value = 1, message = "Delay minutes must be at least 1")
        Integer delayMinutes,
        @Size(max = 500, message = "Delay reason must not exceed 500 characters")
        String delayReason) {

    public DelayManagerSessionRequest {
        if (delayReason != null) {
            String trimmed = delayReason.trim();
            delayReason = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
