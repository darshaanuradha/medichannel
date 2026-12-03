package com.medichannel.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/** One saved version of a consultation's notes. Rows are never updated or deleted. */
@Entity
@Table(name = "consultation_note_revisions", schema = "public")
public class ConsultationNoteRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    @Column(name = "diagnosis_ciphertext")
    private String diagnosisCiphertext;

    @Column(name = "advice_ciphertext")
    private String adviceCiphertext;

    @Column(name = "prescription_ciphertext")
    private String prescriptionCiphertext;

    @Column(name = "edited_by_user_id", nullable = false)
    private Long editedByUserId;

    @Column(name = "edited_at", nullable = false)
    private OffsetDateTime editedAt;

    protected ConsultationNoteRevision() {
    }

    public ConsultationNoteRevision(Long appointmentId, String diagnosis, String advice,
            String prescription, Long editedByUserId, OffsetDateTime editedAt) {
        this.appointmentId = appointmentId;
        this.diagnosisCiphertext = diagnosis;
        this.adviceCiphertext = advice;
        this.prescriptionCiphertext = prescription;
        this.editedByUserId = editedByUserId;
        this.editedAt = editedAt;
    }

    public Long getId() {
        return id;
    }

    public String getDiagnosisCiphertext() {
        return diagnosisCiphertext;
    }

    public String getAdviceCiphertext() {
        return adviceCiphertext;
    }

    public String getPrescriptionCiphertext() {
        return prescriptionCiphertext;
    }

    public Long getEditedByUserId() {
        return editedByUserId;
    }

    public OffsetDateTime getEditedAt() {
        return editedAt;
    }
}
