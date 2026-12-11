package com.medichannel.backend.repository;

import com.medichannel.backend.entity.AccountStatus;
import java.time.Instant;
import java.time.OffsetDateTime;

public record AuthenticatedUserView(
        String role,
        AccountStatus accountStatus,
        boolean mustChangePassword,
        boolean locked,
        OffsetDateTime lockedUntil) {

    public AuthenticatedUserView(String role, AccountStatus accountStatus) {
        this(role, accountStatus, false, false, null);
    }

    public boolean isCurrentlyLocked(Instant now) {
        if (!locked) {
            return false;
        }
        return lockedUntil == null || lockedUntil.toInstant().isAfter(now);
    }
}
