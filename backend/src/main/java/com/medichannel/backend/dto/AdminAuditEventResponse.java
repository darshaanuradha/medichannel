package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/** One read-only audit event (FR-021): operational metadata + client IP only, never medical data. */
public record AdminAuditEventResponse(
        String id,
        OffsetDateTime occurredAt,
        String actorId,
        String action,
        String targetType,
        String targetId,
        String ipAddress) {
}
