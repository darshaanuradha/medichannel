package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record NotificationResponse(
        Long id,
        String notificationType,
        String message,
        boolean read,
        OffsetDateTime createdAt) {
}
