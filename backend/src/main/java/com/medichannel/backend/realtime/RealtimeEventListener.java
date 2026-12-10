package com.medichannel.backend.realtime;

import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes WebSocket STOMP updates strictly after database transactions commit.
 */
@Component
public class RealtimeEventListener {

    private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

    public RealtimeEventListener(ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider) {
        this.messagingTemplateProvider = Objects.requireNonNull(messagingTemplateProvider);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSessionQueueUpdated(SessionQueueUpdateEvent event) {
        if (event == null || event.payload() == null || event.payload().sessionId() == null) {
            return;
        }
        SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
        if (template != null) {
            template.convertAndSend(
                    "/topic/sessions/" + event.payload().sessionId() + "/queue",
                    event.payload());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSessionAvailabilityUpdated(SessionAvailabilityUpdateEvent event) {
        if (event == null || event.payload() == null || event.payload().sessionId() == null) {
            return;
        }
        SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
        if (template != null) {
            template.convertAndSend(
                    "/topic/sessions/" + event.payload().sessionId() + "/availability",
                    event.payload());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserNotificationCreated(UserNotificationEvent event) {
        if (event == null
                || event.recipientUserId() == null
                || event.recipientUserId() <= 0
                || event.notification() == null) {
            return;
        }
        SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
        if (template != null) {
            template.convertAndSendToUser(
                    String.valueOf(event.recipientUserId()),
                    "/queue/notifications",
                    event.notification());
        }
    }
}
