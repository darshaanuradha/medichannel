package com.medichannel.backend.controller;

import java.security.Principal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Controller;

/**
 * Handles private consultation typing indicator frames (RT-03).
 * Participant authorization is enforced by WebSocketAuthChannelInterceptor.
 */
@Controller
public class ConsultationStompTypingController {

    private final SimpMessagingTemplate messagingTemplate;

    public ConsultationStompTypingController(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = Objects.requireNonNull(messagingTemplate);
    }

    public record TypingRequest(boolean typing) {
    }

    public record TypingEvent(
            long appointmentId,
            long senderUserId,
            String senderRole,
            boolean typing,
            OffsetDateTime sentAt) {
    }

    @MessageMapping("/consultations/{appointmentId}/typing")
    public void broadcastTyping(
            @DestinationVariable long appointmentId,
            @Payload(required = false) TypingRequest request,
            Principal principal) {
        if (!(principal instanceof UsernamePasswordAuthenticationToken auth)
                || !(auth.getPrincipal() instanceof Long senderUserId)) {
            return;
        }
        String senderRole = auth.getAuthorities().stream()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .findFirst()
                .orElse("CUSTOMER");

        TypingEvent payload = new TypingEvent(
                appointmentId,
                senderUserId,
                senderRole,
                request != null && request.typing(),
                OffsetDateTime.now(ZoneOffset.UTC));

        messagingTemplate.convertAndSend(
                "/topic/consultations/" + appointmentId + "/typing",
                payload);
    }
}
