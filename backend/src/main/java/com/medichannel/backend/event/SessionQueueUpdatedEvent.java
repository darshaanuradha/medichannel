package com.medichannel.backend.event;

public record SessionQueueUpdatedEvent(
        Long sessionId,
        String sessionStatus,
        int nowServingNumber,
        int delayMinutes) {
}
