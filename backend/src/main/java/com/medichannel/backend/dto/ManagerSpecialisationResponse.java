package com.medichannel.backend.dto;

public record ManagerSpecialisationResponse(
        Long id,
        String name,
        String description,
        boolean active) {
}
