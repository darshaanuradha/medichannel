package com.medichannel.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

public record AppointmentResponse(
        Long appointmentId,
        Long sessionId,
        String bookingReference,
        Integer appointmentNumber,
        String status,
        String paymentStatus,
        OffsetDateTime bookedAt,
        OffsetDateTime estimatedTime,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        String sessionStatus,
        BigDecimal fee,
        Long doctorId,
        String doctorName,
        String specialisationName,
        Long roomId,
        String roomNumber,
        String roomLocation,
        String reason,
        Integer nowServing,
        Integer patientsAhead) {
}
