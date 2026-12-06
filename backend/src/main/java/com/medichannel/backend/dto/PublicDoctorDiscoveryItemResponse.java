package com.medichannel.backend.dto;

import java.math.BigDecimal;
import java.util.List;

public record PublicDoctorDiscoveryItemResponse(
        Long id,
        String displayName,
        String slmcNumber,
        Long specialisationId,
        String specialisationName,
        String qualifications,
        BigDecimal consultationFee,
        String bio,
        List<PublicSessionSummaryResponse> sessions) {
}
