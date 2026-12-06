package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record AppointmentCancellationResponse(
        Long appointmentId,
        String bookingReference,
        Long sessionId,
        int appointmentNumber,
        String status,
        String paymentStatus,
        OffsetDateTime cancelledAt) {
}
