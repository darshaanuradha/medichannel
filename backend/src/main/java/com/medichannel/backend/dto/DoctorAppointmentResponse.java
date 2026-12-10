package com.medichannel.backend.dto;

import com.medichannel.backend.entity.Appointment;

/**
 * Appointment fields a treating doctor sees in their session queue (FR-012).
 * Patient name is decrypted exclusively for the doctor owning the session.
 */
public record DoctorAppointmentResponse(
        Long id,
        int appointmentNumber,
        String bookingReference,
        String patientName,
        String status,
        String paymentStatus) {

    public static DoctorAppointmentResponse from(Appointment appointment) {
        return from(appointment, null);
    }

    public static DoctorAppointmentResponse from(Appointment appointment, String patientName) {
        return new DoctorAppointmentResponse(
                appointment.getId(),
                appointment.getAppointmentNumber(),
                appointment.getBookingReference(),
                patientName,
                appointment.getStatus(),
                appointment.getPaymentStatus());
    }
}
