package com.medichannel.backend.dto;

import com.medichannel.backend.entity.AccountStatus;
import java.time.OffsetDateTime;

public record StaffAccountSummary(
        Long id,
        String displayName,
        String email,
        String role,
        AccountStatus accountStatus,
        OffsetDateTime createdAt) {
}
