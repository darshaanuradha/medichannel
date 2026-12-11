package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/** One saved version of the notes. {@code editedByMe} is true when the signed-in doctor saved it. */
public record ConsultationNoteRevisionResponse(
        Long id,
        OffsetDateTime editedAt,
        boolean editedByMe,
        String diagnosis,
        String advice,
        String prescription) {
}
