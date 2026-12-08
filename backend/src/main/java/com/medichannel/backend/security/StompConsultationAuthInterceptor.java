package com.medichannel.backend.security;

import com.medichannel.backend.service.ConsultationRoomService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

@Component
public class StompConsultationAuthInterceptor implements ChannelInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final Set<String> CANONICAL_ROLES =
            Set.of("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER");
    private static final Pattern SUBSCRIBE_CONSULTATION_PATTERN =
            Pattern.compile("^/topic/consultations/([1-9]\\d{0,18})(?:/typing)?$");
    private static final Pattern SUBSCRIBE_USER_NOTIFICATIONS_PATTERN =
            Pattern.compile("^/topic/users/([1-9]\\d{0,18})/notifications$");
    private static final Pattern SUBSCRIBE_PUBLIC_SESSION_PATTERN =
            Pattern.compile("^/topic/sessions/(?:availability|[1-9]\\d{0,18}/(?:availability|queue))$");
    private static final Pattern SEND_CONSULTATION_PATTERN =
            Pattern.compile("^/app/consultations/([1-9]\\d{0,18})/(?:chat|typing)$");

    private final JwtService jwtService;
    private final RevokedTokenService revokedTokenService;
    private final ConsultationRoomService consultationRoomService;

    public StompConsultationAuthInterceptor(
            JwtService jwtService,
            RevokedTokenService revokedTokenService,
            ConsultationRoomService consultationRoomService) {
        this.jwtService = Objects.requireNonNull(jwtService);
        this.revokedTokenService = Objects.requireNonNull(revokedTokenService);
        this.consultationRoomService = Objects.requireNonNull(consultationRoomService);
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT) {
            authenticateConnect(accessor);
        } else if (command == StompCommand.SUBSCRIBE) {
            authorizeSubscribe(accessor);
        } else if (command == StompCommand.SEND) {
            authorizeSend(accessor);
        }

        return message;
    }

    private void authenticateConnect(StompHeaderAccessor accessor) {
        String authHeader = accessor.getFirstNativeHeader("Authorization");
        // Allow anonymous read-only connections strictly for public RT-01/RT-02 session topics.
        // Private topics and all SEND frames still enforce requireActivePrincipal on every frame.
        if (authHeader == null) {
            return;
        }
        if (!authHeader.startsWith(BEARER_PREFIX)) {
            throw new AccessDeniedException("Authentication required");
        }
        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new AccessDeniedException("Authentication required");
        }

        JWTClaimsSet claims;
        try {
            claims = jwtService.validateToken(token);
        } catch (RuntimeException exception) {
            throw new AccessDeniedException("Invalid authentication token");
        }

        Long userId = parseUserId(claims.getSubject());
        Object roleClaim = claims.getClaim("role");
        String jti = claims.getJWTID();
        Instant expiresAt = claims.getExpirationTime() == null
                ? null
                : claims.getExpirationTime().toInstant();

        if (userId == null
                || !(roleClaim instanceof String role)
                || !CANONICAL_ROLES.contains(role)
                || jti == null
                || jti.isBlank()
                || expiresAt == null
                || !expiresAt.isAfter(Instant.now())
                || revokedTokenService.isRevoked(jti)) {
            throw new AccessDeniedException("Invalid or revoked authentication token");
        }

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        userId,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        authentication.setDetails(new JwtAuthenticationDetails(jti, expiresAt));
        accessor.setUser(authentication);
    }

    private void authorizeSubscribe(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null) {
            throw new AccessDeniedException("Destination is required");
        }

        if (SUBSCRIBE_PUBLIC_SESSION_PATTERN.matcher(destination).matches()) {
            if (accessor.getUser() != null) {
                requireActivePrincipal(accessor);
            }
            return;
        }

        VerifiedPrincipal principal = requireActivePrincipal(accessor);

        Matcher consultationMatcher = SUBSCRIBE_CONSULTATION_PATTERN.matcher(destination);
        if (consultationMatcher.matches()) {
            Long appointmentId = Long.parseLong(consultationMatcher.group(1));
            consultationRoomService.authorizeStompSubscribe(
                    principal.userId(), principal.role(), appointmentId);
            return;
        }

        Matcher notificationsMatcher = SUBSCRIBE_USER_NOTIFICATIONS_PATTERN.matcher(destination);
        if (notificationsMatcher.matches()) {
            Long targetUserId = Long.parseLong(notificationsMatcher.group(1));
            if (!"CUSTOMER".equals(principal.role())
                    || !Objects.equals(principal.userId(), targetUserId)) {
                throw new AccessDeniedException("Access denied");
            }
            return;
        }

        throw new AccessDeniedException("Subscription destination is not allowed");
    }

    private void authorizeSend(StompHeaderAccessor accessor) {
        VerifiedPrincipal principal = requireActivePrincipal(accessor);
        String destination = accessor.getDestination();
        if (destination == null) {
            throw new AccessDeniedException("Destination is required");
        }

        Matcher matcher = SEND_CONSULTATION_PATTERN.matcher(destination);
        if (!matcher.matches()) {
            throw new AccessDeniedException("Send destination is not allowed");
        }

        Long appointmentId = Long.parseLong(matcher.group(1));
        consultationRoomService.authorizeStompSend(
                principal.userId(), principal.role(), appointmentId);
    }

    private VerifiedPrincipal requireActivePrincipal(StompHeaderAccessor accessor) {
        if (!(accessor.getUser() instanceof Authentication authentication)
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long userId)
                || !(authentication.getDetails() instanceof JwtAuthenticationDetails details)
                || authentication.getAuthorities().size() != 1) {
            throw new AccessDeniedException("Authentication required");
        }

        if (!details.expiresAt().isAfter(Instant.now())
                || revokedTokenService.isRevoked(details.jti())) {
            throw new AccessDeniedException("Session expired or revoked");
        }

        String authority = authentication.getAuthorities().iterator().next().getAuthority();
        if (authority == null || !authority.startsWith("ROLE_")) {
            throw new AccessDeniedException("Access denied");
        }
        String role = authority.substring("ROLE_".length());
        return new VerifiedPrincipal(userId, role);
    }

    private static Long parseUserId(String subject) {
        if (subject == null || subject.isBlank()) {
            return null;
        }
        try {
            long value = Long.parseLong(subject);
            return value > 0 ? value : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private record VerifiedPrincipal(Long userId, String role) {
    }
}
