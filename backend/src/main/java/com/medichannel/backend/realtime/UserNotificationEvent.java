package com.medichannel.backend.realtime;

import com.medichannel.backend.dto.NotificationResponse;

public record UserNotificationEvent(
        Long recipientUserId,
        NotificationResponse notification) {
}
