package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record ConsultationNotesResponse(
        OffsetDateTime startedAt,
        OffsetDateTime endedAt,
        String diagnosis,
        String advice,
        String prescription) {
}
