package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagerSpecialisationRequest(
        @NotBlank(message = "Specialisation name is required")
        @Size(max = 150, message = "Specialisation name must not exceed 150 characters")
        String name,
        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,
        Boolean active) {

    public ManagerSpecialisationRequest {
        if (name != null) {
            name = name.trim();
        }
        if (description != null) {
            String trimmed = description.trim();
            description = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
