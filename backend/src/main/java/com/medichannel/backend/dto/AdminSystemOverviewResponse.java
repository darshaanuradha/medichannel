package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/** AD-04 (proposed): event counts only, for events after {@code since} (the last 24 hours). */
public record AdminSystemOverviewResponse(
        OffsetDateTime since,
        long auditEvents,
        long accountsCreated,
        long accountsDeactivated,
        long passwordResets) {
}
