package com.medichannel.backend.dto;

import java.math.BigDecimal;

public record DoctorLoadReportItem(
        Long doctorId,
        String doctorName,
        String specialisationName,
        long sessionCount,
        long totalCapacity,
        long bookedCount,
        long completedCount,
        long noShowCount,
        BigDecimal utilizationPercentage) {
}
