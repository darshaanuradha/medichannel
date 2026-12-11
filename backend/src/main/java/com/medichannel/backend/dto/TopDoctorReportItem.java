package com.medichannel.backend.dto;

import java.math.BigDecimal;

public record TopDoctorReportItem(
        Long doctorId,
        String doctorName,
        String specialisationName,
        long appointmentCount,
        long completedCount,
        BigDecimal revenue) {
}
