package com.medichannel.backend.dto;

import java.util.List;

public record CustomerChatHistoryResponse(
        Long appointmentId,
        String appointmentStatus,
        boolean canSendMessages,
        List<CustomerChatMessageResponse> messages) {
}
