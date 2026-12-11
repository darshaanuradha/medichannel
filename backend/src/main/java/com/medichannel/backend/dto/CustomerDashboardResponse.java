package com.medichannel.backend.dto;

import java.util.List;

public record CustomerDashboardResponse(
        long totalAppointments,
        long upcomingAppointments,
        long completedAppointments,
        long cancelledAppointments,
        long consultedDoctors,
        long unreadNotifications,
        List<CustomerAppointmentSummaryResponse> upcomingPreview,
        List<CustomerAppointmentSummaryResponse> recentAppointments,
        List<CustomerNotificationResponse> recentNotifications) {
}
