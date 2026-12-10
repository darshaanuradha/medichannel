package com.medichannel.backend.dto;

/**
 * AD-01 (proposed — pending TL-01 approval): safe account summary returned to ADMIN.
 * Deliberately excludes email, password, password hash, email HMAC and ciphertext.
 */
public record AdminAccountResponse(String userId, String role, boolean active) {
}
