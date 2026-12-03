package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

public record ReissuedStaffActivationCodeResponse(
        long staffAccountId,
        String activationCode,
        OffsetDateTime expiresAt) {
}
