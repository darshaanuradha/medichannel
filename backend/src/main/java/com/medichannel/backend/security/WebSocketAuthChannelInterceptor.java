package com.medichannel.backend.security;

import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.text.ParseException;
import java.util.Date;
import java.util.List;
import java.util.Objects;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

@Component
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {

    private static final Pattern CONSULTATION_TOPIC =
            Pattern.compile("^/topic/consultations/(\\d+)/messages$");

    private final JwtService jwtService;
    private final RevokedTokenService revokedTokenService;
    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final AppointmentRepository appointmentRepository;

    public WebSocketAuthChannelInterceptor(
            JwtService jwtService,
            RevokedTokenService revokedTokenService,
            UserRepository userRepository,
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository) {
        this.jwtService = Objects.requireNonNull(jwtService);
        this.revokedTokenService = Objects.requireNonNull(revokedTokenService);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String authHeader = accessor.getFirstNativeHeader("Authorization");
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                throw new AccessDeniedException("WebSocket authentication required");
            }
            String token = authHeader.substring("Bearer ".length()).trim();
            UsernamePasswordAuthenticationToken auth = authenticate(token);
            accessor.setUser(auth);
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            if (destination != null) {
                Matcher matcher = CONSULTATION_TOPIC.matcher(destination);
                if (matcher.matches()) {
                    if (!(accessor.getUser() instanceof UsernamePasswordAuthenticationToken auth)
                            || !(auth.getPrincipal() instanceof Long userId)) {
                        throw new AccessDeniedException("Authentication required");
                    }
                    Long appointmentId = Long.parseLong(matcher.group(1));
                    boolean isCustomer = auth.getAuthorities().stream()
                            .anyMatch(a -> "ROLE_CUSTOMER".equals(a.getAuthority()));
                    if (!isCustomer) {
                        throw new AccessDeniedException("Access denied");
                    }
                    var patient = patientRepository.findByUserId(userId)
                            .orElseThrow(() -> new AccessDeniedException("Access denied"));
                    if (appointmentRepository.findByIdAndPatientId(appointmentId, patient.getId()).isEmpty()) {
                        throw new AccessDeniedException("Access denied");
                    }
                }
            }
        }
        return message;
    }

    private UsernamePasswordAuthenticationToken authenticate(String token) {
        try {
            JWTClaimsSet claims = jwtService.validateToken(token);
            String subject = claims.getSubject();
            String jti = claims.getJWTID();
            String role = claims.getStringClaim("role");
            Date expiresAt = claims.getExpirationTime();
            if (subject == null || jti == null || role == null || expiresAt == null) {
                throw new AccessDeniedException("Invalid token");
            }
            if (revokedTokenService.isRevoked(jti)) {
                throw new AccessDeniedException("Revoked token");
            }
            long userId = Long.parseLong(subject);
            var userView = userRepository.findAuthenticationViewById(userId)
                    .orElseThrow(() -> new AccessDeniedException("User not found"));
            if (userView.accountStatus() != AccountStatus.ACTIVE || !role.equals(userView.role())) {
                throw new AccessDeniedException("Inactive account");
            }
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                    userId,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            auth.setDetails(new JwtAuthenticationDetails(jti, expiresAt.toInstant()));
            return auth;
        } catch (ParseException | NumberFormatException exception) {
            throw new AccessDeniedException("Invalid token", exception);
        }
    }
}
