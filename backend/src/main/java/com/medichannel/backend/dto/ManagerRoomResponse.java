package com.medichannel.backend.dto;

public record ManagerRoomResponse(
        Long id,
        String roomNumber,
        String location,
        boolean active) {
}
