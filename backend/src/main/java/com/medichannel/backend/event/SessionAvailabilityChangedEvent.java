package com.medichannel.backend.event;

public record SessionAvailabilityChangedEvent(
        Long sessionId,
        int numbersRemaining,
        int maxPatients) {
}
