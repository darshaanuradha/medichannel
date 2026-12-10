package com.medichannel.backend.dto;

import java.util.List;

public record NotificationFeedResponse(
        List<NotificationResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        long unreadCount) {
}
