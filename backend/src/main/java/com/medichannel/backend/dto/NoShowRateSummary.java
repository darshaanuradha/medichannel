package com.medichannel.backend.dto;

import java.math.BigDecimal;

public record NoShowRateSummary(
        long totalEligibleAppointments,
        long noShowCount,
        BigDecimal noShowRatePercentage) {
}
