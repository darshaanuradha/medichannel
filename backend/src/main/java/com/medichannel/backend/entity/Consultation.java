package com.medichannel.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "consultations", schema = "public")
public class Consultation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false, unique = true)
    private Appointment appointment;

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

    public Long getId() {
        return id;
    }

    public Appointment getAppointment() {
        return appointment;
    }

    public void setAppointment(Appointment appointment) {
        this.appointment = appointment;
    }

    @JsonIgnore
    public String getDiagnosisCiphertext() {
        return diagnosisCiphertext;
    }

    public void setDiagnosisCiphertext(String diagnosisCiphertext) {
        this.diagnosisCiphertext = diagnosisCiphertext;
    }

    @JsonIgnore
    public String getAdviceCiphertext() {
        return adviceCiphertext;
    }

    public void setAdviceCiphertext(String adviceCiphertext) {
        this.adviceCiphertext = adviceCiphertext;
    }

    @JsonIgnore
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

    public void setEndedAt(OffsetDateTime endedAt) {
        this.endedAt = endedAt;
    }
}
