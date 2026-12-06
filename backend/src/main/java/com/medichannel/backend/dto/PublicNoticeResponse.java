package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record PublicNoticeResponse(
        Long id,
        String title,
        String content,
        OffsetDateTime publishedAt) {
}
