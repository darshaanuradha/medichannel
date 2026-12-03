package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/**
 * AD-03 (proposed — pending TL-01 approval): one-time reset result. The temporary password is
 * returned only in this response and is never stored in plaintext or logged.
 */
public record AdminPasswordResetResponse(
        String userId,
        String role,
        String temporaryPassword,
        OffsetDateTime expiresAt) {

    @Override
    public String toString() {
        return "AdminPasswordResetResponse[userId=" + userId + ", role=" + role
                + ", temporaryPassword=[REDACTED], expiresAt=" + expiresAt + "]";
    }
}
