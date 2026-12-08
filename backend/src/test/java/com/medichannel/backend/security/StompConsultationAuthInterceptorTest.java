package com.medichannel.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.service.ConsultationRoomService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class StompConsultationAuthInterceptorTest {

    private static final Instant FUTURE_EXPIRY = Instant.parse("2099-01-01T00:00:00Z");
    private static final Instant PAST_EXPIRY = Instant.parse("2020-01-01T00:00:00Z");

    private JwtService jwtService;
    private RevokedTokenService revokedTokenService;
    private ConsultationRoomService consultationRoomService;
    private StompConsultationAuthInterceptor interceptor;
    private MessageChannel channel;

    @BeforeEach
    void setUp() {
        jwtService = mock(JwtService.class);
        revokedTokenService = mock(RevokedTokenService.class);
        consultationRoomService = mock(ConsultationRoomService.class);
        interceptor = new StompConsultationAuthInterceptor(
                jwtService, revokedTokenService, consultationRoomService);
        channel = mock(MessageChannel.class);
    }

    @Test
    void connectAuthenticatesValidJwtAndSupportsReconnectWithFreshToken() {
        when(jwtService.validateToken("valid-jwt-1")).thenReturn(claims("42", "CUSTOMER", "jti-1", FUTURE_EXPIRY));
        when(jwtService.validateToken("valid-jwt-2")).thenReturn(claims("42", "CUSTOMER", "jti-2", FUTURE_EXPIRY));
        when(revokedTokenService.isRevoked("jti-1")).thenReturn(false);
        when(revokedTokenService.isRevoked("jti-2")).thenReturn(false);

        StompHeaderAccessor connect1 = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect1.setLeaveMutable(true);
        connect1.addNativeHeader("Authorization", "Bearer valid-jwt-1");
        interceptor.preSend(MessageBuilder.createMessage(new byte[0], connect1.getMessageHeaders()), channel);

        Authentication auth1 = assertInstanceOf(Authentication.class, connect1.getUser());
        assertEquals(42L, auth1.getPrincipal());
        assertEquals("ROLE_CUSTOMER", auth1.getAuthorities().iterator().next().getAuthority());

        // Simulate reconnect with a fresh token and subsequent SUBSCRIBE + SEND
        StompHeaderAccessor reconnect = StompHeaderAccessor.create(StompCommand.CONNECT);
        reconnect.setLeaveMutable(true);
        reconnect.addNativeHeader("Authorization", "Bearer valid-jwt-2");
        interceptor.preSend(MessageBuilder.createMessage(new byte[0], reconnect.getMessageHeaders()), channel);

        Authentication auth2 = assertInstanceOf(Authentication.class, reconnect.getUser());
        interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/consultations/501", auth2), channel);
        interceptor.preSend(frameWithUser(StompCommand.SEND, "/app/consultations/501/chat", auth2), channel);

        verify(consultationRoomService).authorizeStompSubscribe(42L, "CUSTOMER", 501L);
        verify(consultationRoomService).authorizeStompSend(42L, "CUSTOMER", 501L);
    }

    @Test
    void connectRejectsInvalidExpiredRevokedAndNonCanonicalTokensWhileAllowingAnonymousReadOnlyConnect() {
        // Anonymous CONNECT (no Authorization header) leaves principal null and is allowed strictly for public session topics
        StompHeaderAccessor anonymousConnect = StompHeaderAccessor.create(StompCommand.CONNECT);
        anonymousConnect.setLeaveMutable(true);
        interceptor.preSend(MessageBuilder.createMessage(new byte[0], anonymousConnect.getMessageHeaders()), channel);
        org.junit.jupiter.api.Assertions.assertNull(anonymousConnect.getUser());

        // Malformed Authorization header is still rejected immediately
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(connectFrame("Basic abc"), channel));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(connectFrame("Bearer "), channel));

        when(jwtService.validateToken("bad")).thenThrow(new IllegalArgumentException("bad signature"));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(connectFrame("Bearer bad"), channel));

        when(jwtService.validateToken("expired")).thenReturn(claims("42", "CUSTOMER", "jti-exp", PAST_EXPIRY));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(connectFrame("Bearer expired"), channel));

        when(jwtService.validateToken("revoked")).thenReturn(claims("42", "CUSTOMER", "jti-rev", FUTURE_EXPIRY));
        when(revokedTokenService.isRevoked("jti-rev")).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(connectFrame("Bearer revoked"), channel));

        when(jwtService.validateToken("bad-role")).thenReturn(claims("42", "PATIENT", "jti-role", FUTURE_EXPIRY));
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(connectFrame("Bearer bad-role"), channel));
    }

    @Test
    void anonymousSessionMaySubscribeOnlyToApprovedPublicRt01Rt02TopicsAndNeverToPrivateTopicsOrSend() {
        // Approved public RT-01/RT-02 topics allowed anonymously
        interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/sessions/availability", null), channel);
        interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/sessions/20/availability", null), channel);
        interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/sessions/20/queue", null), channel);

        // Private topics and non-allowlisted destinations remain strictly denied for anonymous sessions
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/consultations/501", null), channel));
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/users/42/notifications", null), channel));
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/sessions/0/queue", null), channel));
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SEND, "/app/consultations/501/chat", null), channel));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/topic/all",
        "/topic/consultations/0",
        "/topic/consultations/abc",
        "/topic/consultations/501/extra",
        "/queue/consultations/501"
    })
    void subscribeRejectsNonAllowlistedDestinations(String destination) {
        Authentication principal = authenticatedPrincipal(42L, "CUSTOMER", "jti-ok", FUTURE_EXPIRY);
        when(revokedTokenService.isRevoked("jti-ok")).thenReturn(false);

        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, destination, principal), channel));
        verify(consultationRoomService, never()).authorizeStompSubscribe(any(), any(), any());
    }

    @Test
    void subscribeAuthorizesTypingTopicAndEnforcesParticipantAndRevocationChecks() {
        Authentication customer = authenticatedPrincipal(42L, "CUSTOMER", "jti-ok", FUTURE_EXPIRY);
        when(revokedTokenService.isRevoked("jti-ok")).thenReturn(false);

        interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/consultations/501/typing", customer), channel);
        verify(consultationRoomService).authorizeStompSubscribe(42L, "CUSTOMER", 501L);

        // Revoked token mid-session is blocked on next frame
        when(revokedTokenService.isRevoked("jti-ok")).thenReturn(true);
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/consultations/501", customer), channel));

        // Manager role denied by consultation service
        Authentication manager = authenticatedPrincipal(99L, "MANAGER", "jti-mgr", FUTURE_EXPIRY);
        when(revokedTokenService.isRevoked("jti-mgr")).thenReturn(false);
        doThrow(new AccessDeniedException("Access denied"))
                .when(consultationRoomService)
                .authorizeStompSubscribe(99L, "MANAGER", 501L);

        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SUBSCRIBE, "/topic/consultations/501", manager), channel));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/app/consultations/0/chat",
        "/app/consultations/501/admin",
        "/topic/consultations/501",
        "/app/other"
    })
    void sendRejectsNonAllowlistedDestinations(String destination) {
        Authentication principal = authenticatedPrincipal(42L, "CUSTOMER", "jti-ok", FUTURE_EXPIRY);
        when(revokedTokenService.isRevoked("jti-ok")).thenReturn(false);

        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SEND, destination, principal), channel));
        verify(consultationRoomService, never()).authorizeStompSend(any(), any(), any());
    }

    @Test
    void sendRejectsExpiredPrincipalUnstartedRoomAndEndedRoom() {
        Authentication expired = authenticatedPrincipal(42L, "CUSTOMER", "jti-exp", PAST_EXPIRY);
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SEND, "/app/consultations/501/chat", expired), channel));
        verify(consultationRoomService, never()).authorizeStompSend(any(), any(), any());

        Authentication customer = authenticatedPrincipal(42L, "CUSTOMER", "jti-ok", FUTURE_EXPIRY);
        when(revokedTokenService.isRevoked("jti-ok")).thenReturn(false);
        doThrow(new ConsultationRoomService.ConsultationEndedException())
                .when(consultationRoomService)
                .authorizeStompSend(42L, "CUSTOMER", 501L);

        assertThrows(
                ConsultationRoomService.ConsultationEndedException.class,
                () -> interceptor.preSend(frameWithUser(StompCommand.SEND, "/app/consultations/501/chat", customer), channel));
    }

    @Test
    void subscribeAuthorizesOwnCustomerNotificationTopicAndDeniesCrossUserOrStaff() {
        Authentication owner = authenticatedPrincipal(42L, "CUSTOMER", "jti-owner", FUTURE_EXPIRY);
        Authentication manager = authenticatedPrincipal(42L, "MANAGER", "jti-mgr", FUTURE_EXPIRY);
        Authentication doctor = authenticatedPrincipal(42L, "DOCTOR", "jti-doc", FUTURE_EXPIRY);
        when(revokedTokenService.isRevoked("jti-owner")).thenReturn(false);
        when(revokedTokenService.isRevoked("jti-mgr")).thenReturn(false);
        when(revokedTokenService.isRevoked("jti-doc")).thenReturn(false);

        // Recipient customer allowed on own notification topic
        interceptor.preSend(
                frameWithUser(StompCommand.SUBSCRIBE, "/topic/users/42/notifications", owner), channel);

        // Cross-user subscription denied
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(
                        frameWithUser(StompCommand.SUBSCRIBE, "/topic/users/43/notifications", owner),
                        channel));

        // Non-customer roles denied even on matching numeric ID
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(
                        frameWithUser(StompCommand.SUBSCRIBE, "/topic/users/42/notifications", manager),
                        channel));
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(
                        frameWithUser(StompCommand.SUBSCRIBE, "/topic/users/42/notifications", doctor),
                        channel));

        // Clients cannot SEND to notification topics
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(
                        frameWithUser(StompCommand.SEND, "/topic/users/42/notifications", owner),
                        channel));
    }

    private static Message<byte[]> connectFrame(String authorizationHeader) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setLeaveMutable(true);
        accessor.addNativeHeader("Authorization", authorizationHeader);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static Message<byte[]> frameWithUser(
            StompCommand command,
            String destination,
            Authentication principal) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setDestination(destination);
        accessor.setUser(principal);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static Authentication authenticatedPrincipal(
            Long userId,
            String role,
            String jti,
            Instant expiresAt) {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        auth.setDetails(new JwtAuthenticationDetails(jti, expiresAt));
        return auth;
    }

    private static JWTClaimsSet claims(String subject, String role, String jti, Instant expiresAt) {
        return new JWTClaimsSet.Builder()
                .subject(subject)
                .jwtID(jti)
                .expirationTime(Date.from(expiresAt))
                .claim("role", role)
                .build();
    }
}
