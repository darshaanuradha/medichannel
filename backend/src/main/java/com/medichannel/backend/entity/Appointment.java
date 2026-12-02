package com.medichannel.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/**
 * Maps the {@code appointments} table for the booking engine.
 */
@Entity
@Table(name = "appointments", schema = "public")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "appointment_number", nullable = false)
    private Integer appointmentNumber;

    @Column(name = "booking_reference", nullable = false, unique = true, length = 100)
    private String bookingReference;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "payment_status", nullable = false, length = 30)
    private String paymentStatus;

    @Column(name = "booked_at", nullable = false)
    private OffsetDateTime bookedAt;

    protected Appointment() {
    }

    public Appointment(Long patientId, Long sessionId, int appointmentNumber,
            String bookingReference, OffsetDateTime bookedAt) {
        this.patientId = patientId;
        this.sessionId = sessionId;
        this.appointmentNumber = appointmentNumber;
        this.bookingReference = bookingReference;
        this.status = "booked";
        this.paymentStatus = "pending";
        this.bookedAt = bookedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getPatientId() {
        return patientId;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public int getAppointmentNumber() {
        return appointmentNumber;
    }

    public String getBookingReference() {
        return bookingReference;
    }

    public String getStatus() {
        return status;
    }

    public String getPaymentStatus() {
        return paymentStatus;
    }

    public OffsetDateTime getBookedAt() {
        return bookedAt;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
