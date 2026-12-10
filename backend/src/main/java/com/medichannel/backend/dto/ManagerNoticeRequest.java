package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagerNoticeRequest(
        @NotBlank(message = "Notice title is required")
        @Size(max = 255, message = "Notice title must not exceed 255 characters")
        String title,
        @NotBlank(message = "Notice content is required")
        @Size(max = 10000, message = "Notice content must not exceed 10000 characters")
        String content,
        Boolean published) {

    public ManagerNoticeRequest {
        if (title != null) {
            title = title.trim();
        }
        if (content != null) {
            content = content.trim();
        }
    }
}
