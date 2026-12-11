package com.medichannel.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ManagerDailyRevenueReportResponse(
        LocalDate fromDate,
        LocalDate toDate,
        long totalPaidAppointments,
        BigDecimal totalRevenue,
        BigDecimal totalCashRevenue,
        BigDecimal totalCardRevenue,
        List<DailyRevenueDayItem> dailyBreakdown) {

    public ManagerDailyRevenueReportResponse {
        dailyBreakdown = dailyBreakdown == null ? List.of() : List.copyOf(dailyBreakdown);
    }
}
