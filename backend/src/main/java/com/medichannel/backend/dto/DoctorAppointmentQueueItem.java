package com.medichannel.backend.dto;

public record DoctorAppointmentQueueItem(
        Long appointmentId,
        Long sessionId,
        Long patientId,
        Integer appointmentNumber,
        String status,
        String sessionType) {
}
