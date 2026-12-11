package com.medichannel.backend.dto;

import java.time.LocalDate;

public record DailyAppointmentSummaryItem(
        LocalDate date,
        long totalAppointments,
        long completedCount,
        long cancelledCount,
        long noShowCount) {
}
