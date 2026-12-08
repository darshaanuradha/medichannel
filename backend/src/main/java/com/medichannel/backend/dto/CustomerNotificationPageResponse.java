package com.medichannel.backend.dto;

import java.util.List;

public record CustomerNotificationPageResponse(
        List<CustomerNotificationResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious,
        long unreadCount) {
}
