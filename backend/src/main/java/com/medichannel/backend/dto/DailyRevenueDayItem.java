package com.medichannel.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyRevenueDayItem(
        LocalDate date,
        long paidAppointmentsCount,
        BigDecimal totalRevenue,
        BigDecimal cashRevenue,
        BigDecimal cardRevenue) {
}
