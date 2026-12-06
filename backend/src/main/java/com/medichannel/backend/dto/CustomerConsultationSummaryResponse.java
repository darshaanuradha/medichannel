package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerConsultationSummaryResponse(
        Long appointmentId,
        String bookingReference,
        int appointmentNumber,
        String patientFullName,
        String doctorName,
        String doctorSlmcNumber,
        String specialisationName,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        String appointmentStatus,
        OffsetDateTime startedAt,
        OffsetDateTime endedAt,
        String diagnosis,
        String advice,
        String prescription,
        boolean hasFeedback) {
}
