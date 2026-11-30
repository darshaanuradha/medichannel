package com.medichannel.backend.dto;

import java.util.List;

public record StaffAccountPageResponse(
        List<StaffAccountSummary> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
