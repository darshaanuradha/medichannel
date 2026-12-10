package com.medichannel.backend.dto;

import java.util.List;

public record PublicDoctorSearchResponse(
        List<PublicDoctorDiscoveryItemResponse> items,
        int page,
        int size,
        long totalItems,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious) {
}
