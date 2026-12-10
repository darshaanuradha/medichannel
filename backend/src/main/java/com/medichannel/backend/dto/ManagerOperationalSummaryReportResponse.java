package com.medichannel.backend.dto;

import java.time.LocalDate;
import java.util.List;

public record ManagerOperationalSummaryReportResponse(
        LocalDate fromDate,
        LocalDate toDate,
        List<DailyAppointmentSummaryItem> appointmentsPerDay,
        SessionModeSplitSummary modeSplit,
        NoShowRateSummary noShowRate,
        List<TopDoctorReportItem> topDoctors,
        List<DoctorAverageRatingItem> doctorRatings) {

    public ManagerOperationalSummaryReportResponse {
        appointmentsPerDay = appointmentsPerDay == null ? List.of() : List.copyOf(appointmentsPerDay);
        topDoctors = topDoctors == null ? List.of() : List.copyOf(topDoctors);
        doctorRatings = doctorRatings == null ? List.of() : List.copyOf(doctorRatings);
    }
}
