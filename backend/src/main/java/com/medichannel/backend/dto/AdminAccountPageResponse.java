package com.medichannel.backend.dto;

import java.util.List;

/**
 * AD-02 (proposed — pending TL-01 approval of pagination fields): one page of safe account summaries.
 */
public record AdminAccountPageResponse(
        List<AdminAccountResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
