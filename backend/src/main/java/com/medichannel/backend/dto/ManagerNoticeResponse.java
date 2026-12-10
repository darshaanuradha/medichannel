package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record ManagerNoticeResponse(
        Long id,
        Long createdBy,
        String title,
        String content,
        boolean published,
        OffsetDateTime publishedAt,
        OffsetDateTime createdAt) {
}
