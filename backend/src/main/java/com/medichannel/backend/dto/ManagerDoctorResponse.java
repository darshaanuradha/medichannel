package com.medichannel.backend.dto;

import java.math.BigDecimal;

public record ManagerDoctorResponse(
        Long id,
        Long userId,
        Long specialisationId,
        String specialisationName,
        String displayName,
        String slmcNumber,
        String qualifications,
        BigDecimal consultationFee,
        String bio,
        boolean active) {
}
