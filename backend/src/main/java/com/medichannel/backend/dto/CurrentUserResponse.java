package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CurrentUserResponse(String userId, String role, String displayName) {

    public CurrentUserResponse(String userId, String role) {
        this(userId, role, null);
    }
}
