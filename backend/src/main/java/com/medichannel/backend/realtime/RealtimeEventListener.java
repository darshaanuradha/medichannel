package com.medichannel.backend.realtime;

import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes WebSocket STOMP and public SSE updates strictly after database transactions commit.
 */
@Component
public class RealtimeEventListener {

    private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;
    private final ObjectProvider<PublicAvailabilityStreamService> publicAvailabilityStreamProvider;

    public RealtimeEventListener(ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider) {
        this(messagingTemplateProvider, null);
    }

    @Autowired
    public RealtimeEventListener(
            ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider,
            ObjectProvider<PublicAvailabilityStreamService> publicAvailabilityStreamProvider) {
        this.messagingTemplateProvider = Objects.requireNonNull(messagingTemplateProvider);
        this.publicAvailabilityStreamProvider = publicAvailabilityStreamProvider;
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
        if (publicAvailabilityStreamProvider != null) {
            PublicAvailabilityStreamService streamService = publicAvailabilityStreamProvider.getIfAvailable();
            if (streamService != null) {
                streamService.broadcast(event.payload());
            }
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
