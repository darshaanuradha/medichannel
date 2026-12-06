package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerAppointmentDetailResponse(
        Long appointmentId,
        String bookingReference,
        Long sessionId,
        Long doctorId,
        String doctorName,
        String slmcNumber,
        String specialisationName,
        String qualifications,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        String roomNumber,
        String roomLocation,
        int appointmentNumber,
        LocalTime estimatedTime,
        OffsetDateTime estimatedDateTime,
        BigDecimal fee,
        String status,
        String paymentStatus,
        String sessionStatus,
        int delayMinutes,
        Integer nowServingNumber,
        Integer patientsAhead,
        String reason,
        OffsetDateTime bookedAt,
        OffsetDateTime cancelledAt) {
}
