package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record ManagerFeedbackResponse(
        Long id,
        Long appointmentId,
        Long doctorId,
        String doctorName,
        String specialisationName,
        String patientName,
        Integer rating,
        String comment,
        String status,
        OffsetDateTime createdAt) {
}
