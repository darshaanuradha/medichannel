package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ConsultationChatMessageRequest;
import com.medichannel.backend.dto.ConsultationChatMessageResponse;
import com.medichannel.backend.service.ConsultationRoomService;
import java.security.Principal;
import java.util.Objects;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

@Controller
public class ConsultationStompController {

    private final ConsultationRoomService consultationRoomService;
    private final SimpMessagingTemplate messagingTemplate;

    public ConsultationStompController(
            ConsultationRoomService consultationRoomService,
            SimpMessagingTemplate messagingTemplate) {
        this.consultationRoomService = Objects.requireNonNull(consultationRoomService);
        this.messagingTemplate = Objects.requireNonNull(messagingTemplate);
    }

    @MessageMapping("/consultations/{appointmentId}/chat")
    public void handleChatMessage(
            @DestinationVariable Long appointmentId,
            ConsultationChatMessageRequest request,
            Principal principal) {
        if (!(principal instanceof Authentication authentication)
                || !(authentication.getPrincipal() instanceof Long userId)
                || authentication.getAuthorities().size() != 1) {
            throw new AccessDeniedException("Authentication required");
        }

        String authority = authentication.getAuthorities().iterator().next().getAuthority();
        if (authority == null || !authority.startsWith("ROLE_")) {
            throw new AccessDeniedException("Access denied");
        }
        String role = authority.substring("ROLE_".length());

        ConsultationChatMessageResponse saved = consultationRoomService.sendConsultationMessage(
                userId,
                role,
                appointmentId,
                request != null ? request.content() : null);

        messagingTemplate.convertAndSend("/topic/consultations/" + appointmentId, saved);
    }
}
