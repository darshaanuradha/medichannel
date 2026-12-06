package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerFeedbackResponse(
        Long appointmentId,
        String doctorName,
        boolean submitted,
        Long feedbackId,
        Integer rating,
        String comment,
        String status,
        OffsetDateTime createdAt) {
}
