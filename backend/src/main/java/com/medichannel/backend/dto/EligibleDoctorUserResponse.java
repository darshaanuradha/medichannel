package com.medichannel.backend.dto;

public record EligibleDoctorUserResponse(
        Long id,
        String accountStatus,
        String displayName) {
}
