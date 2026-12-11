package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/**
 * Non-PII real-time slot availability update payload broadcast on /topic/sessions/{sessionId}/availability.
 */
public record SessionAvailabilityUpdatePayload(
        Long sessionId,
        String sessionStatus,
        int maxPatients,
        int highestAppointmentNumber,
        long bookedCount,
        int remainingSlots,
        OffsetDateTime updatedAt) {
}
