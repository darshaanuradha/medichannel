package com.medichannel.backend.dto;

import java.util.List;

/** AD-04 (proposed): one page of audit events, newest first. */
public record AdminAuditEventPageResponse(
        List<AdminAuditEventResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
