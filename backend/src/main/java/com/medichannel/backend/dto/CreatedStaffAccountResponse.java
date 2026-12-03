package com.medichannel.backend.dto;

import com.medichannel.backend.entity.AccountStatus;
import java.time.OffsetDateTime;

public record CreatedStaffAccountResponse(
        Long id,
        String displayName,
        String email,
        StaffAccountRole role,
        AccountStatus accountStatus,
        String activationCode,
        OffsetDateTime expiresAt) {
}
