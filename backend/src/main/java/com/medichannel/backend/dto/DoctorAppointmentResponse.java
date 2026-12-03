package com.medichannel.backend.dto;

import com.medichannel.backend.entity.Appointment;

/**
 * Appointment fields a doctor may see in a session list. Patient names are
 * stored encrypted and no decryption path exists yet, so no patient identity
 * is returned here.
 */
public record DoctorAppointmentResponse(
        Long id,
        int appointmentNumber,
        String bookingReference,
        String status,
        String paymentStatus) {

    public static DoctorAppointmentResponse from(Appointment appointment) {
        return new DoctorAppointmentResponse(
                appointment.getId(),
                appointment.getAppointmentNumber(),
                appointment.getBookingReference(),
                appointment.getStatus(),
                appointment.getPaymentStatus());
    }
}
