package com.medichannel.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

public record ManagerReceptionAppointmentResponse(
        Long appointmentId,
        Integer appointmentNumber,
        Long sessionId,
        LocalDate sessionDate,
        LocalTime sessionStartTime,
        String doctorName,
        String specialisationName,
        String roomNumber,
        Long patientUserId,
        String patientName,
        String patientPhone,
        String status,
        String paymentStatus,
        BigDecimal amount,
        String paymentMethod,
        OffsetDateTime paidAt,
        OffsetDateTime estimatedTime) {
}
