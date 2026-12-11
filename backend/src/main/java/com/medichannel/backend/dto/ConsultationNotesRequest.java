package com.medichannel.backend.dto;

import jakarta.validation.constraints.Size;

/** Clinical notes entered by the doctor. A null field clears that note. */
public record ConsultationNotesRequest(
        @Size(max = 4000, message = "Diagnosis is too long") String diagnosis,
        @Size(max = 4000, message = "Advice is too long") String advice,
        @Size(max = 4000, message = "Prescription is too long") String prescription) {
}
