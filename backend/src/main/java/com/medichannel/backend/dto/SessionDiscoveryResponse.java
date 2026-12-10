package com.medichannel.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record SessionDiscoveryResponse(
        Long sessionId,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        String sessionStatus,
        Integer maxPatients,
        Integer minutesPerPatient,
        BigDecimal fee,
        Integer delayMinutes,
        Integer availableAppointments,
        Long doctorId,
        String doctorName,
        String specialisationName,
        Long roomId,
        String roomNumber,
        String roomLocation) {
}
