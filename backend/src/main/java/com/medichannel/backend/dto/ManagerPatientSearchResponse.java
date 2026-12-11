package com.medichannel.backend.dto;

/**
 * Reception-safe patient search hit for walk-in booking lookup (FR-017, PRIV-001).
 * Exposes only operational identity fields (never clinical notes or raw NIC/phone).
 */
public record ManagerPatientSearchResponse(
        Long userId,
        Long patientId,
        String fullName,
        String maskedPhone,
        String maskedNic) {
}
