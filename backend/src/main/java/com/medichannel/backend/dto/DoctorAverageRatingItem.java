package com.medichannel.backend.dto;

import java.math.BigDecimal;

public record DoctorAverageRatingItem(
        Long doctorId,
        String doctorName,
        String specialisationName,
        long approvedReviewCount,
        BigDecimal averageRating) {
}
