package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.SessionAvailabilityUpdateMessage;
import com.medichannel.backend.dto.SessionQueueUpdateMessage;
import com.medichannel.backend.event.SessionAvailabilityChangedEvent;
import com.medichannel.backend.event.SessionQueueUpdatedEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;

class SessionRealtimeStompPublisherTest {

    @Test
    @SuppressWarnings("unchecked")
    void publishesAvailabilityUpdatesAfterBookingAndCancellationToApprovedPublicTopics() {
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
        ObjectProvider<SimpMessagingTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(template);

        SessionRealtimeStompPublisher publisher = new SessionRealtimeStompPublisher(provider);

        // Booking exhausts last slot -> bookingOpen becomes false
        publisher.onSessionAvailabilityChanged(new SessionAvailabilityChangedEvent(20L, 0, 15));

        ArgumentCaptor<SessionAvailabilityUpdateMessage> allCaptor =
                ArgumentCaptor.forClass(SessionAvailabilityUpdateMessage.class);
        ArgumentCaptor<SessionAvailabilityUpdateMessage> sessionCaptor =
                ArgumentCaptor.forClass(SessionAvailabilityUpdateMessage.class);
        verify(template).convertAndSend(eq("/topic/sessions/availability"), allCaptor.capture());
        verify(template).convertAndSend(eq("/topic/sessions/20/availability"), sessionCaptor.capture());

        SessionAvailabilityUpdateMessage fullPayload = allCaptor.getValue();
        assertEquals(20L, fullPayload.sessionId());
        assertEquals(0, fullPayload.numbersRemaining());
        assertEquals(15, fullPayload.maxPatients());
        assertFalse(fullPayload.bookingOpen());
        assertNotNull(fullPayload.eventId());
        assertNotNull(fullPayload.updatedAt());
        assertEquals(fullPayload.eventId(), sessionCaptor.getValue().eventId());

        // Cancellation frees a slot -> bookingOpen returns true with fresh eventId
        publisher.onSessionAvailabilityChanged(new SessionAvailabilityChangedEvent(20L, 1, 15));
        ArgumentCaptor<SessionAvailabilityUpdateMessage> secondCaptor =
                ArgumentCaptor.forClass(SessionAvailabilityUpdateMessage.class);
        verify(template, org.mockito.Mockito.times(2))
                .convertAndSend(eq("/topic/sessions/20/availability"), secondCaptor.capture());
        SessionAvailabilityUpdateMessage reopened = secondCaptor.getAllValues().get(1);
        assertEquals(1, reopened.numbersRemaining());
        assertTrue(reopened.bookingOpen());
        assertNotEquals(fullPayload.eventId(), reopened.eventId());

        // Invalid events are safely ignored
        publisher.onSessionAvailabilityChanged(null);
        publisher.onSessionAvailabilityChanged(new SessionAvailabilityChangedEvent(0L, 5, 10));
        verify(template, never()).convertAndSend(eq("/topic/sessions/0/availability"), any(Object.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishesQueueProgressUpdatesToSessionQueueTopicOnly() {
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
        ObjectProvider<SimpMessagingTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(template);

        SessionRealtimeStompPublisher publisher = new SessionRealtimeStompPublisher(provider);
        publisher.onSessionQueueUpdated(new SessionQueueUpdatedEvent(20L, "in_progress", 4, 15));

        ArgumentCaptor<SessionQueueUpdateMessage> captor =
                ArgumentCaptor.forClass(SessionQueueUpdateMessage.class);
        verify(template).convertAndSend(eq("/topic/sessions/20/queue"), captor.capture());
        SessionQueueUpdateMessage payload = captor.getValue();
        assertEquals(20L, payload.sessionId());
        assertEquals("IN_PROGRESS", payload.sessionStatus());
        assertEquals(4, payload.nowServingNumber());
        assertEquals(15, payload.delayMinutes());
        assertNotNull(payload.eventId());
        assertNotNull(payload.updatedAt());
    }
}
