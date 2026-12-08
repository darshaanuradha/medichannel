package com.medichannel.backend.service;

import com.medichannel.backend.dto.SessionAvailabilityUpdateMessage;
import com.medichannel.backend.dto.SessionQueueUpdateMessage;
import com.medichannel.backend.event.SessionAvailabilityChangedEvent;
import com.medichannel.backend.event.SessionQueueUpdatedEvent;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class SessionRealtimeStompPublisher {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final String ALL_AVAILABILITY_TOPIC = "/topic/sessions/availability";
    public static final String SESSION_TOPIC_PREFIX = "/topic/sessions/";
    public static final String AVAILABILITY_SUFFIX = "/availability";
    public static final String QUEUE_SUFFIX = "/queue";

    private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

    public SessionRealtimeStompPublisher(
            ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider) {
        this.messagingTemplateProvider = Objects.requireNonNull(messagingTemplateProvider);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSessionAvailabilityChanged(SessionAvailabilityChangedEvent event) {
        if (event == null || event.sessionId() == null || event.sessionId() <= 0) {
            return;
        }
        SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
        if (template == null) {
            return;
        }

        int remaining = Math.max(0, event.numbersRemaining());
        int maxPatients = Math.max(0, event.maxPatients());
        SessionAvailabilityUpdateMessage payload = new SessionAvailabilityUpdateMessage(
                UUID.randomUUID().toString(),
                event.sessionId(),
                remaining,
                maxPatients,
                remaining > 0,
                OffsetDateTime.now(COLOMBO_ZONE));

        template.convertAndSend(ALL_AVAILABILITY_TOPIC, payload);
        template.convertAndSend(
                SESSION_TOPIC_PREFIX + event.sessionId() + AVAILABILITY_SUFFIX, payload);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSessionQueueUpdated(SessionQueueUpdatedEvent event) {
        if (event == null || event.sessionId() == null || event.sessionId() <= 0) {
            return;
        }
        SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
        if (template == null) {
            return;
        }

        String normalizedStatus = event.sessionStatus() == null
                ? "IN_PROGRESS"
                : event.sessionStatus().trim().toUpperCase(Locale.ROOT);
        SessionQueueUpdateMessage payload = new SessionQueueUpdateMessage(
                UUID.randomUUID().toString(),
                event.sessionId(),
                normalizedStatus,
                Math.max(0, event.nowServingNumber()),
                Math.max(0, event.delayMinutes()),
                OffsetDateTime.now(COLOMBO_ZONE));

        template.convertAndSend(
                SESSION_TOPIC_PREFIX + event.sessionId() + QUEUE_SUFFIX, payload);
    }
}
