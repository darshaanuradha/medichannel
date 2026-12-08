package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record SessionAvailabilityUpdateMessage(
        String eventId,
        Long sessionId,
        int numbersRemaining,
        int maxPatients,
        boolean bookingOpen,
        OffsetDateTime updatedAt) {
}
