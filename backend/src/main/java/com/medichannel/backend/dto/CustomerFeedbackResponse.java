package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record CustomerFeedbackResponse(
        Long id,
        Long appointmentId,
        Integer rating,
        String comment,
        String status,
        OffsetDateTime createdAt) {
}
