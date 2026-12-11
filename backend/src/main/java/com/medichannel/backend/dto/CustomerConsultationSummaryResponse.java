package com.medichannel.backend.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

public record CustomerConsultationSummaryResponse(
        Long appointmentId,
        Long sessionId,
        String bookingReference,
        Integer appointmentNumber,
        String appointmentStatus,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        String doctorName,
        String specialisationName,
        String reason,
        boolean consultationRecorded,
        String diagnosis,
        String advice,
        String prescription,
        OffsetDateTime startedAt,
        OffsetDateTime endedAt) {

    public CustomerConsultationSummaryResponse(
            Long appointmentId,
            String bookingReference,
            Integer appointmentNumber,
            String appointmentStatus,
            LocalDate sessionDate,
            LocalTime startTime,
            LocalTime endTime,
            String sessionType,
            String doctorName,
            String specialisationName,
            String reason,
            boolean consultationRecorded,
            String diagnosis,
            String advice,
            String prescription,
            OffsetDateTime startedAt,
            OffsetDateTime endedAt) {
        this(
                appointmentId,
                null,
                bookingReference,
                appointmentNumber,
                appointmentStatus,
                sessionDate,
                startTime,
                endTime,
                sessionType,
                doctorName,
                specialisationName,
                reason,
                consultationRecorded,
                diagnosis,
                advice,
                prescription,
                startedAt,
                endedAt);
    }
}
