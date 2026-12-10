package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record PublicFeedbackResponse(
        Long id,
        Long doctorId,
        String doctorName,
        String specialisationName,
        Integer rating,
        String comment,
        OffsetDateTime createdAt) {
}
