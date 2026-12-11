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
        Integer currentAppointmentNumber,
        Integer remainingSlots) {

    public ManagerSessionResponse(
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
        this(
                id,
                doctorId,
                doctorName,
                specialisationName,
                roomId,
                roomNumber,
                sessionDate,
                startTime,
                endTime,
                sessionType,
                minutesPerPatient,
                maxPatients,
                fee,
                bookedCount,
                status,
                delayMinutes,
                currentAppointmentNumber,
                computeRemaining(status, maxPatients, (int) bookedCount));
    }

    private static int computeRemaining(String status, Integer maxPatients, int used) {
        if ("CANCELLED".equalsIgnoreCase(status) || "COMPLETED".equalsIgnoreCase(status)) {
            return 0;
        }
        int cap = maxPatients != null ? maxPatients : 0;
        return Math.max(0, cap - Math.max(0, used));
    }
}
