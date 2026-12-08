package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.event.UserNotificationEvent;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class UserNotificationStompPublisher {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final String USER_NOTIFICATIONS_TOPIC_PREFIX = "/topic/users/";
    public static final String USER_NOTIFICATIONS_TOPIC_SUFFIX = "/notifications";

    private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

    public UserNotificationStompPublisher(
            ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider) {
        this.messagingTemplateProvider = Objects.requireNonNull(messagingTemplateProvider);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onUserNotification(UserNotificationEvent event) {
        if (event == null || event.userId() == null || event.userId() <= 0) {
            return;
        }

        SimpMessagingTemplate messagingTemplate = messagingTemplateProvider.getIfAvailable();
        if (messagingTemplate == null) {
            return;
        }

        CustomerNotificationResponse payload = new CustomerNotificationResponse(
                event.notificationId(),
                event.notificationType(),
                event.message(),
                false,
                OffsetDateTime.now(COLOMBO_ZONE));

        String destination =
                USER_NOTIFICATIONS_TOPIC_PREFIX + event.userId() + USER_NOTIFICATIONS_TOPIC_SUFFIX;
        messagingTemplate.convertAndSend(destination, payload);
    }
}
