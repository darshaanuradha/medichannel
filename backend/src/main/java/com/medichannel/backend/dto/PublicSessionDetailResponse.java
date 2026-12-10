package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PublicSessionDetailResponse(
        Long id,
        Long doctorId,
        String doctorName,
        String slmcNumber,
        Long specialisationId,
        String specialisationName,
        String qualifications,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        String roomNumber,
        String roomLocation,
        BigDecimal fee,
        String status,
        int maxPatients,
        int minutesPerPatient,
        int delayMinutes,
        int numbersRemaining,
        boolean bookingOpen,
        OffsetDateTime bookingClosesAt) {
}
