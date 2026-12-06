package com.medichannel.backend.dto;

public record CustomerProfileResponse(
        String fullName,
        String nic,
        String dateOfBirth,
        String gender,
        String phone,
        String email,
        String address) {
}
