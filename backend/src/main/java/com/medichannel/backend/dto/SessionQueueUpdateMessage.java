package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record SessionQueueUpdateMessage(
        String eventId,
        Long sessionId,
        String sessionStatus,
        int nowServingNumber,
        int delayMinutes,
        OffsetDateTime updatedAt) {
}
