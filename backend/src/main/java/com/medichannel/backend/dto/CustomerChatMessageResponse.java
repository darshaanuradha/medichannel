package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record CustomerChatMessageResponse(
        Long id,
        String senderRole,
        boolean ownMessage,
        String message,
        OffsetDateTime sentAt) {
}
