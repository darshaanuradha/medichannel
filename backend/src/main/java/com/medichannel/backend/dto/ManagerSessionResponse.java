package com.medichannel.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record ManagerSessionResponse(
        Long id,
        Long doctorId,
        String doctorName,
        String specialisationName,
        Long roomId,
        String roomNumber,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        Integer minutesPerPatient,
        Integer maxPatients,
        BigDecimal fee,
        long bookedCount,
        String status,
        Integer delayMinutes,
        Integer currentAppointmentNumber) {
}
