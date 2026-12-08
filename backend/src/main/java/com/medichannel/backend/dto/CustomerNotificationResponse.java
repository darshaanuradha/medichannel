package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record CustomerNotificationResponse(
        Long notificationId,
        String notificationType,
        String message,
        boolean read,
        OffsetDateTime createdAt) {
}
