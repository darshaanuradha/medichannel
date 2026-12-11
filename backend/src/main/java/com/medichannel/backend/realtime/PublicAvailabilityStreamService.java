package com.medichannel.backend.realtime;

import com.medichannel.backend.dto.SessionAvailabilityUpdatePayload;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Public read-only Server-Sent Events broadcaster for RT-02 live slot availability
 * so unauthenticated guests viewing the public directory or session details receive
 * instant remaining-slot updates while keeping STOMP WebSockets strictly JWT-authenticated.
 */
@Service
public class PublicAvailabilityStreamService {

    private static final long STREAM_TIMEOUT_MS = 5 * 60 * 1000L;
    private static final int MAX_ACTIVE_EMITTERS = 500;

    private final Set<SseEmitter> emitters = new CopyOnWriteArraySet<>();

    public SseEmitter register() {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        if (emitters.size() >= MAX_ACTIVE_EMITTERS) {
            emitter.complete();
            return emitter;
        }
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            emitter.complete();
        });
        emitter.onError(ignored -> emitters.remove(emitter));
        try {
            emitter.send(SseEmitter.event().name("connected").data("ok"));
        } catch (IOException exception) {
            emitters.remove(emitter);
            emitter.complete();
        }
        return emitter;
    }

    public void broadcast(SessionAvailabilityUpdatePayload payload) {
        if (payload == null || payload.sessionId() == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("availability").data(payload));
            } catch (IOException | IllegalStateException exception) {
                emitters.remove(emitter);
                try {
                    emitter.complete();
                } catch (RuntimeException ignored) {
                    // Already closed
                }
            }
        }
    }

    int activeSubscriberCount() {
        return emitters.size();
    }
}
