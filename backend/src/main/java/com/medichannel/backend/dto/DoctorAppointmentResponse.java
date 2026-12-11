package com.medichannel.backend.dto;

import com.medichannel.backend.entity.Appointment;

/**
 * Appointment fields a treating doctor sees in their session queue (FR-012).
 * Patient name and reason for visit are decrypted exclusively for the doctor owning the session.
 */
public record DoctorAppointmentResponse(
        Long id,
        int appointmentNumber,
        String bookingReference,
        String patientName,
        String reason,
        String status,
        String paymentStatus) {

    public static DoctorAppointmentResponse from(Appointment appointment) {
        return from(appointment, null, null);
    }

    public static DoctorAppointmentResponse from(Appointment appointment, String patientName) {
        return from(appointment, patientName, null);
    }

    public static DoctorAppointmentResponse from(
            Appointment appointment, String patientName, String reason) {
        return new DoctorAppointmentResponse(
                appointment.getId(),
                appointment.getAppointmentNumber(),
                appointment.getBookingReference(),
                patientName,
                reason,
                appointment.getStatus(),
                appointment.getPaymentStatus());
    }
}
