package com.medichannel.backend.dto;

import java.math.BigDecimal;

public record SessionModeSplitSummary(
        long physicalSessionCount,
        long onlineSessionCount,
        long physicalBookingCount,
        long onlineBookingCount,
        BigDecimal physicalSessionPercentage,
        BigDecimal onlineSessionPercentage,
        BigDecimal physicalBookingPercentage,
        BigDecimal onlineBookingPercentage) {
}
