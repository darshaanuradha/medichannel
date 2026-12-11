package com.medichannel.backend.dto;

import java.time.LocalDate;
import java.util.List;

public record ManagerDoctorLoadReportResponse(
        LocalDate fromDate,
        LocalDate toDate,
        List<DoctorLoadReportItem> items) {

    public ManagerDoctorLoadReportResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
