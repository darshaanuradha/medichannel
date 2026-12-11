package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotNull;

public record ManagerStatusUpdateRequest(
        @NotNull(message = "Active status is required")
        Boolean active) {
}
