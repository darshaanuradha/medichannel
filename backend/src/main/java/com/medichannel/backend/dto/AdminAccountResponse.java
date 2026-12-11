package com.medichannel.backend.dto;

/**
 * Safe account summary returned to ADMIN (FR-020).
 * Includes identity metadata needed for account administration (display name, email, status, lock)
 * and deliberately excludes passwords, hashes, email HMACs, ciphertexts, tokens, and clinical data.
 */
public record AdminAccountResponse(
        String userId,
        String role,
        boolean active,
        String accountStatus,
        boolean locked,
        String displayName,
        String email) {

    public AdminAccountResponse(String userId, String role, boolean active) {
        this(userId, role, active, active ? "ACTIVE" : "DEACTIVATED", false, null, null);
    }

    @Override
    public String toString() {
        return "AdminAccountResponse[userId=" + userId
                + ", role=" + role
                + ", active=" + active
                + ", accountStatus=" + accountStatus
                + ", locked=" + locked + "]";
    }
}
