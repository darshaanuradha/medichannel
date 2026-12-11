package com.medichannel.backend.security;

import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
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

/**
 * Authenticates STOMP CONNECT frames via JWT and enforces server-side destination authorization.
 */
@Component
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {

    private static final Pattern CONSULTATION_TOPIC =
            Pattern.compile("^/topic/consultations/(\\d+)/(?:messages|typing)$");
    private static final Pattern CONSULTATION_APP_SEND =
            Pattern.compile("^/app/consultations/(\\d+)/typing$");
    private static final Pattern SESSION_QUEUE_TOPIC =
            Pattern.compile("^/topic/sessions/(\\d+)/queue$");
    private static final Pattern SESSION_AVAILABILITY_TOPIC =
            Pattern.compile("^/topic/sessions/(\\d+)/availability$");
    private static final Pattern USER_SCOPED_NOTIFICATION_QUEUE =
            Pattern.compile("^/user/(\\d+)/queue/notifications$");
    private static final String USER_NOTIFICATION_QUEUE = "/user/queue/notifications";
    private static final List<String> QUEUE_VIEWER_APPOINTMENT_STATUSES =
            List.of("BOOKED", "ARRIVED", "IN_CONSULTATION", "COMPLETED");

    private final JwtService jwtService;
    private final RevokedTokenService revokedTokenService;
    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final AppointmentRepository appointmentRepository;
    private final SessionRepository sessionRepository;
    private final DoctorRepository doctorRepository;

    public WebSocketAuthChannelInterceptor(
            JwtService jwtService,
            RevokedTokenService revokedTokenService,
            UserRepository userRepository,
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository) {
        this(
                jwtService,
                revokedTokenService,
                userRepository,
                patientRepository,
                appointmentRepository,
                null,
                null);
    }

    @Autowired
    public WebSocketAuthChannelInterceptor(
            JwtService jwtService,
            RevokedTokenService revokedTokenService,
            UserRepository userRepository,
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository,
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository) {
        this.jwtService = Objects.requireNonNull(jwtService);
        this.revokedTokenService = Objects.requireNonNull(revokedTokenService);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.sessionRepository = sessionRepository;
        this.doctorRepository = doctorRepository;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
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
            authorizeSubscribe(accessor);
        } else if (StompCommand.SEND.equals(accessor.getCommand())) {
            authorizeSend(accessor);
        }
        return message;
    }

    private void authorizeSubscribe(StompHeaderAccessor accessor) {
        AuthenticatedActor actor = requireAuthenticatedActor(accessor);
        String destination = accessor.getDestination();
        if (destination == null || destination.isBlank()) {
            throw new AccessDeniedException("Subscription destination is required");
        }

        if (USER_NOTIFICATION_QUEUE.equals(destination)) {
            return;
        }

        Matcher userQueueMatcher = USER_SCOPED_NOTIFICATION_QUEUE.matcher(destination);
        if (userQueueMatcher.matches()) {
            long targetUserId = parsePositiveLong(userQueueMatcher.group(1));
            if (targetUserId != actor.userId()) {
                throw new AccessDeniedException("Cannot subscribe to another user's notifications");
            }
            return;
        }

        Matcher availabilityMatcher = SESSION_AVAILABILITY_TOPIC.matcher(destination);
        if (availabilityMatcher.matches()) {
            parsePositiveLong(availabilityMatcher.group(1));
            return;
        }

        Matcher queueMatcher = SESSION_QUEUE_TOPIC.matcher(destination);
        if (queueMatcher.matches()) {
            long sessionId = parsePositiveLong(queueMatcher.group(1));
            authorizeSessionQueueSubscription(actor, sessionId);
            return;
        }

        Matcher consultationMatcher = CONSULTATION_TOPIC.matcher(destination);
        if (consultationMatcher.matches()) {
            long appointmentId = parsePositiveLong(consultationMatcher.group(1));
            authorizeConsultationSubscription(actor, appointmentId, false);
            return;
        }

        throw new AccessDeniedException("Unauthorized subscription destination");
    }

    private void authorizeSend(StompHeaderAccessor accessor) {
        AuthenticatedActor actor = requireAuthenticatedActor(accessor);
        String destination = accessor.getDestination();
        if (destination == null || destination.isBlank() || !destination.startsWith("/app/")) {
            throw new AccessDeniedException("Direct client publishing to broker topics is forbidden");
        }
        Matcher typingMatcher = CONSULTATION_APP_SEND.matcher(destination);
        if (typingMatcher.matches()) {
            long appointmentId = parsePositiveLong(typingMatcher.group(1));
            authorizeConsultationSubscription(actor, appointmentId, true);
            return;
        }
        throw new AccessDeniedException("Unauthorized application destination");
    }

    private void authorizeSessionQueueSubscription(AuthenticatedActor actor, long sessionId) {
        if (hasRole(actor.auth(), "ROLE_MANAGER") || hasRole(actor.auth(), "ROLE_ADMIN")) {
            if (sessionRepository != null && !sessionRepository.existsById(sessionId)) {
                throw new AccessDeniedException("Access denied");
            }
            return;
        }
        if (hasRole(actor.auth(), "ROLE_DOCTOR")) {
            if (doctorRepository == null || sessionRepository == null) {
                throw new AccessDeniedException("Access denied");
            }
            Doctor doctor = doctorRepository.findByUserIdAndActiveTrue(actor.userId())
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            Session session = sessionRepository.findById(sessionId)
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            if (!Objects.equals(doctor.getId(), session.getDoctorId())) {
                throw new AccessDeniedException("Access denied");
            }
            return;
        }
        if (hasRole(actor.auth(), "ROLE_CUSTOMER")) {
            var patient = patientRepository.findByUserId(actor.userId())
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            boolean enrolled = appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                    patient.getId(),
                    sessionId,
                    QUEUE_VIEWER_APPOINTMENT_STATUSES);
            if (!enrolled) {
                throw new AccessDeniedException("Access denied");
            }
            return;
        }
        throw new AccessDeniedException("Access denied");
    }

    private void authorizeConsultationSubscription(
            AuthenticatedActor actor,
            long appointmentId,
            boolean requireActiveConsultation) {
        com.medichannel.backend.entity.Appointment appointment;
        Session session = null;

        if (hasRole(actor.auth(), "ROLE_CUSTOMER")) {
            var patient = patientRepository.findByUserId(actor.userId())
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            appointment = appointmentRepository.findByIdAndPatientId(appointmentId, patient.getId())
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            if (sessionRepository != null) {
                session = sessionRepository.findById(appointment.getSessionId())
                        .orElseThrow(() -> new AccessDeniedException("Access denied"));
            }
        } else if (hasRole(actor.auth(), "ROLE_DOCTOR")
                && doctorRepository != null
                && sessionRepository != null) {
            Doctor doctor = doctorRepository.findByUserIdAndActiveTrue(actor.userId())
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            appointment = appointmentRepository.findById(appointmentId)
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            session = sessionRepository.findById(appointment.getSessionId())
                    .orElseThrow(() -> new AccessDeniedException("Access denied"));
            if (!Objects.equals(doctor.getId(), session.getDoctorId())) {
                throw new AccessDeniedException("Access denied");
            }
        } else {
            throw new AccessDeniedException("Access denied");
        }

        if (session != null && !"ONLINE".equalsIgnoreCase(session.getSessionType())) {
            throw new AccessDeniedException("Consultation room is available only for online sessions");
        }

        String status = appointment.getStatus();
        if (requireActiveConsultation) {
            if (!"IN_CONSULTATION".equals(status)) {
                throw new AccessDeniedException("Consultation room is not active");
            }
        } else if (!"IN_CONSULTATION".equals(status) && !"COMPLETED".equals(status)) {
            throw new AccessDeniedException("Consultation room has not been opened by the doctor");
        }
    }

    private AuthenticatedActor requireAuthenticatedActor(StompHeaderAccessor accessor) {
        if (!(accessor.getUser() instanceof UsernamePasswordAuthenticationToken auth)
                || !(auth.getPrincipal() instanceof Long userId)
                || userId <= 0) {
            throw new AccessDeniedException("Authentication required");
        }
        Object detailsObj = auth.getDetails();
        if (detailsObj instanceof WebSocketAuthDetails wsDetails) {
            verifySessionStillValid(userId, auth, wsDetails.jti(), wsDetails.sessionJti(), wsDetails.expiresAt());
        } else if (detailsObj instanceof JwtAuthenticationDetails jwtDetails) {
            verifySessionStillValid(userId, auth, jwtDetails.jti(), null, jwtDetails.expiresAt());
        }
        return new AuthenticatedActor(auth, userId);
    }

    private void verifySessionStillValid(
            long userId,
            UsernamePasswordAuthenticationToken auth,
            String jti,
            String sessionJti,
            Instant expiresAt) {
        Instant now = Instant.now();
        if (expiresAt == null || !expiresAt.isAfter(now)) {
            throw new AccessDeniedException("Session expired");
        }
        if ((jti != null && revokedTokenService.isRevoked(jti))
                || (sessionJti != null && revokedTokenService.isRevoked(sessionJti))) {
            throw new AccessDeniedException("Revoked token");
        }
        var userView = userRepository.findAuthenticationViewById(userId)
                .orElseThrow(() -> new AccessDeniedException("User not found"));
        if (userView.accountStatus() != AccountStatus.ACTIVE
                || userView.mustChangePassword()
                || userView.isCurrentlyLocked(now)
                || !hasRole(auth, "ROLE_" + userView.role())) {
            throw new AccessDeniedException("Inactive account");
        }
    }

    private static long parsePositiveLong(String raw) {
        try {
            long value = Long.parseLong(raw);
            if (value <= 0) {
                throw new AccessDeniedException("Invalid destination identifier");
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new AccessDeniedException("Invalid destination identifier", exception);
        }
    }

    private static boolean hasRole(UsernamePasswordAuthenticationToken auth, String role) {
        return auth.getAuthorities().stream()
                .anyMatch(authority -> role.equals(authority.getAuthority()));
    }

    private UsernamePasswordAuthenticationToken authenticate(String token) {
        try {
            JWTClaimsSet claims = jwtService.validateToken(token);
            String subject = claims.getSubject();
            String jti = claims.getJWTID();
            String sessionJti = claims.getStringClaim(JwtService.SESSION_JTI_CLAIM);
            String role = claims.getStringClaim("role");
            Date expiresAt = claims.getExpirationTime();
            if (subject == null || jti == null || role == null || expiresAt == null) {
                throw new AccessDeniedException("Invalid token");
            }
            if (revokedTokenService.isRevoked(jti)
                    || (sessionJti != null && !sessionJti.isBlank() && revokedTokenService.isRevoked(sessionJti))) {
                throw new AccessDeniedException("Revoked token");
            }
            long userId = parsePositiveLong(subject);
            var userView = userRepository.findAuthenticationViewById(userId)
                    .orElseThrow(() -> new AccessDeniedException("User not found"));
            if (userView.accountStatus() != AccountStatus.ACTIVE
                    || userView.mustChangePassword()
                    || userView.isCurrentlyLocked(Instant.now())
                    || !role.equals(userView.role())) {
                throw new AccessDeniedException("Inactive account");
            }
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                    userId,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            auth.setDetails(new WebSocketAuthDetails(jti, sessionJti, expiresAt.toInstant()));
            return auth;
        } catch (JwtService.TokenValidationException | ParseException | NumberFormatException exception) {
            throw new AccessDeniedException("Invalid token", exception);
        }
    }

    private record WebSocketAuthDetails(String jti, String sessionJti, Instant expiresAt) {
    }

    private record AuthenticatedActor(UsernamePasswordAuthenticationToken auth, long userId) {
    }
}
