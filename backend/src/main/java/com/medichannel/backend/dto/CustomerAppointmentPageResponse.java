package com.medichannel.backend.dto;

import java.util.List;

public record CustomerAppointmentPageResponse(
        List<CustomerAppointmentSummaryResponse> items,
        String view,
        int page,
        int size,
        long totalItems,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious,
        long totalAppointmentsCount,
        long upcomingCount,
        long completedCount,
        long distinctDoctorsCount) {
}
