package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotNull;

public record ManagerNoticePublishRequest(
        @NotNull(message = "Published flag is required")
        Boolean published) {
}
