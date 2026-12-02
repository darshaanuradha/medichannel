package com.medichannel.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Maps the {@code sessions} table. Only the columns needed for booking are
 * mapped; other columns keep their database defaults.
 */
@Entity
@Table(name = "sessions", schema = "public")
public class ClinicSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @Column(name = "session_date", nullable = false)
    private LocalDate sessionDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "session_type", nullable = false, length = 50)
    private String sessionType;

    @Column(name = "max_patients", nullable = false)
    private Integer maxPatients;

    @Column(name = "minutes_per_patient", nullable = false)
    private Integer minutesPerPatient;

    @Column(name = "delay_minutes", nullable = false)
    private Integer delayMinutes;

    @Column(name = "next_appointment_number", nullable = false)
    private Integer nextAppointmentNumber;

    @Column(name = "current_appointment_number", nullable = false)
    private Integer currentAppointmentNumber;

    @Column(nullable = false, length = 30)
    private String status;

    protected ClinicSession() {
    }

    public Long getId() {
        return id;
    }

    public Long getDoctorId() {
        return doctorId;
    }

    public LocalDate getSessionDate() {
        return sessionDate;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public String getSessionType() {
        return sessionType;
    }

    public int getMaxPatients() {
        return maxPatients;
    }

    public int getMinutesPerPatient() {
        return minutesPerPatient;
    }

    public int getDelayMinutes() {
        return delayMinutes;
    }

    public int getNextAppointmentNumber() {
        return nextAppointmentNumber;
    }

    public void setNextAppointmentNumber(int nextAppointmentNumber) {
        this.nextAppointmentNumber = nextAppointmentNumber;
    }

    public int getCurrentAppointmentNumber() {
        return currentAppointmentNumber;
    }

    public void setCurrentAppointmentNumber(int currentAppointmentNumber) {
        this.currentAppointmentNumber = currentAppointmentNumber;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
