package com.medichannel.backend.dto;

import java.time.OffsetDateTime;

/** A chat message as shown to its participants. {@code mine} is true when the signed-in user sent it. */
public record ChatMessageResponse(
        Long id,
        OffsetDateTime sentAt,
        boolean mine,
        String message) {
}
