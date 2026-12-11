package com.medichannel.backend.dto;

import com.medichannel.backend.entity.Session;
import java.time.LocalDate;
import java.time.LocalTime;

public record DoctorSessionResponse(
        Long id,
        LocalDate sessionDate,
        LocalTime startTime,
        String sessionType,
        int maxPatients,
        int currentAppointmentNumber,
        String status,
        String roomNumber,
        int delayMinutes) {

    public static DoctorSessionResponse from(Session session) {
        return from(session, null);
    }

    public static DoctorSessionResponse from(Session session, String roomNumber) {
        return new DoctorSessionResponse(
                session.getId(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getSessionType(),
                session.getMaxPatients(),
                session.getCurrentAppointmentNumber(),
                session.getStatus(),
                roomNumber,
                session.getDelayMinutes() != null ? session.getDelayMinutes() : 0);
    }
}
