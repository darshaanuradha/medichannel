package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagerRoomRequest(
        @NotBlank(message = "Room number is required")
        @Size(max = 50, message = "Room number must not exceed 50 characters")
        String roomNumber,
        @Size(max = 255, message = "Location must not exceed 255 characters")
        String location,
        Boolean active) {

    public ManagerRoomRequest {
        if (roomNumber != null) {
            roomNumber = roomNumber.trim();
        }
        if (location != null) {
            String trimmed = location.trim();
            location = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
