package com.medichannel.backend.event;

public record UserNotificationEvent(
        Long userId,
        Long notificationId,
        String notificationType,
        String message) {
}
