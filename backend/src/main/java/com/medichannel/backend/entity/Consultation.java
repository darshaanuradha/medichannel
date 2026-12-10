package com.medichannel.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/**
 * Maps the {@code consultations} table. Clinical text is stored only as
 * ciphertext produced by ClinicalEncryptionService.
 */
@Entity
@Table(name = "consultations", schema = "public")
public class Consultation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "appointment_id", nullable = false, unique = true)
    private Long appointmentId;

    @Column(name = "diagnosis_ciphertext", columnDefinition = "text")
    private String diagnosisCiphertext;

    @Column(name = "advice_ciphertext", columnDefinition = "text")
    private String adviceCiphertext;

    @Column(name = "prescription_ciphertext", columnDefinition = "text")
    private String prescriptionCiphertext;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;

    public Consultation() {
    }

    public Consultation(Long appointmentId, OffsetDateTime startedAt) {
        this.appointmentId = appointmentId;
        this.startedAt = startedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }

    public void setAppointmentId(Long appointmentId) {
        this.appointmentId = appointmentId;
    }

    public String getDiagnosisCiphertext() {
        return diagnosisCiphertext;
    }

    public void setDiagnosisCiphertext(String diagnosisCiphertext) {
        this.diagnosisCiphertext = diagnosisCiphertext;
    }

    public String getAdviceCiphertext() {
        return adviceCiphertext;
    }

    public void setAdviceCiphertext(String adviceCiphertext) {
        this.adviceCiphertext = adviceCiphertext;
    }

    public String getPrescriptionCiphertext() {
        return prescriptionCiphertext;
    }

    public void setPrescriptionCiphertext(String prescriptionCiphertext) {
        this.prescriptionCiphertext = prescriptionCiphertext;
    }

    public OffsetDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(OffsetDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public OffsetDateTime getEndedAt() {
        return endedAt;
    }

    public void replaceNotes(String diagnosis, String advice, String prescription) {
        this.diagnosisCiphertext = diagnosis;
        this.adviceCiphertext = advice;
        this.prescriptionCiphertext = prescription;
    }

    public void end(OffsetDateTime endedAt) {
        this.endedAt = endedAt;
    }

    public void setEndedAt(OffsetDateTime endedAt) {
        this.endedAt = endedAt;
    }
}
