package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/** AD-04 (proposed): one audit event. Ids are strings, like the account DTOs. IP is left out (TL-02). */
public record AdminAuditEventResponse(
        String id,
        OffsetDateTime occurredAt,
        String actorId,
        String action,
        String targetType,
        String targetId) {
}
