package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record ConsultationChatMessageResponse(
        Long messageId,
        Long appointmentId,
        String senderRole,
        String senderLabel,
        boolean fromCurrentUser,
        String content,
        OffsetDateTime sentAt) {
}
