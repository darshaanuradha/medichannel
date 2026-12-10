package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/**
 * Non-PII real-time session queue update payload broadcast on /topic/sessions/{sessionId}/queue.
 */
public record SessionQueueUpdatePayload(
        Long sessionId,
        String sessionStatus,
        Integer currentAppointmentNumber,
        Integer delayMinutes,
        Long updatedAppointmentId,
        Integer updatedAppointmentNumber,
        String updatedAppointmentStatus,
        OffsetDateTime updatedAt) {
}
