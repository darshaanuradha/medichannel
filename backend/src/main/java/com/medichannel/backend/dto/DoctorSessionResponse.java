package com.medichannel.backend.dto;

import com.medichannel.backend.entity.ClinicSession;
import java.time.LocalDate;
import java.time.LocalTime;

public record DoctorSessionResponse(
        Long id,
        LocalDate sessionDate,
        LocalTime startTime,
        String sessionType,
        int maxPatients,
        int currentAppointmentNumber,
        String status) {

    public static DoctorSessionResponse from(ClinicSession session) {
        return new DoctorSessionResponse(
                session.getId(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getSessionType(),
                session.getMaxPatients(),
                session.getCurrentAppointmentNumber(),
                session.getStatus());
    }
}
