package com.medichannel.backend.service;

import com.medichannel.backend.dto.ConsultationChatMessageResponse;
import com.medichannel.backend.dto.CustomerConsultationRoomResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.ChatMessage;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ChatMessageRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConsultationRoomService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final int MAX_CHAT_MESSAGE_LENGTH = 1000;

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final String DOCTOR_ROLE = "DOCTOR";
    private static final Set<String> TERMINAL_APPOINTMENT_STATUSES =
            Set.of("COMPLETED", "CANCELLED", "NO_SHOW");

    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final ConsultationRepository consultationRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final Clock clock;

    @Autowired
    public ConsultationRoomService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            ConsultationRepository consultationRepository,
            ChatMessageRepository chatMessageRepository,
            PersonalDataEncryptionService personalDataEncryptionService) {
        this(
                userRepository,
                appointmentRepository,
                consultationRepository,
                chatMessageRepository,
                personalDataEncryptionService,
                Clock.system(COLOMBO_ZONE));
    }

    public ConsultationRoomService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            ConsultationRepository consultationRepository,
            ChatMessageRepository chatMessageRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.consultationRepository = Objects.requireNonNull(consultationRepository);
        this.chatMessageRepository = Objects.requireNonNull(chatMessageRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public CustomerConsultationRoomResponse getCustomerConsultationRoom(
            Long authenticatedUserId,
            Long appointmentId) {
        ParticipantContext context = authorizeParticipant(
                authenticatedUserId, CUSTOMER_ROLE, appointmentId);

        Appointment appointment = context.appointment();
        Session session = appointment.getSession();
        Doctor doctor = session.getDoctor();
        Optional<Consultation> consultationOpt =
                consultationRepository.findByAppointmentId(appointment.getId());

        String roomStatus = resolveRoomStatus(appointment, consultationOpt.orElse(null));
        boolean canJoin = !"NOT_STARTED".equals(roomStatus);
        boolean canSendMessages = "OPEN".equals(roomStatus);

        List<ConsultationChatMessageResponse> messages = canJoin
                ? chatMessageRepository.findByAppointmentIdOrderBySentAtAsc(appointment.getId())
                        .stream()
                        .map(message -> toMessageResponse(message, authenticatedUserId, doctor.getDisplayName()))
                        .toList()
                : List.of();

        Consultation consultation = consultationOpt.orElse(null);
        return new CustomerConsultationRoomResponse(
                appointment.getId(),
                appointment.getBookingReference(),
                doctor.getDisplayName(),
                doctor.getSpecialisation().getName(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getSessionType().toUpperCase(Locale.ROOT),
                appointment.getStatus().toUpperCase(Locale.ROOT),
                roomStatus,
                canJoin,
                canSendMessages,
                consultation != null ? consultation.getStartedAt() : null,
                consultation != null ? consultation.getEndedAt() : null,
                messages);
    }

    @Transactional
    public ConsultationChatMessageResponse sendConsultationMessage(
            Long authenticatedUserId,
            String role,
            Long appointmentId,
            String rawContent) {
        ParticipantContext context = authorizeParticipant(authenticatedUserId, role, appointmentId);
        String validatedContent = validateChatMessage(rawContent);

        Appointment appointment = context.appointment();
        Consultation consultation = consultationRepository
                .findByAppointmentId(appointment.getId())
                .orElseThrow(ConsultationNotStartedException::new);

        String roomStatus = resolveRoomStatus(appointment, consultation);
        if ("NOT_STARTED".equals(roomStatus)) {
            throw new ConsultationNotStartedException();
        }
        if (!"OPEN".equals(roomStatus)) {
            throw new ConsultationEndedException();
        }

        String encryptedContent = personalDataEncryptionService.encrypt(validatedContent);
        OffsetDateTime sentAt = ZonedDateTime.now(clock)
                .withZoneSameInstant(COLOMBO_ZONE)
                .toOffsetDateTime();

        ChatMessage message = new ChatMessage();
        message.setAppointment(appointment);
        message.setSender(context.user());
        message.setMessageCiphertext(encryptedContent);
        message.setSentAt(sentAt);
        message.setReadStatus(false);

        ChatMessage saved = chatMessageRepository.saveAndFlush(message);
        String doctorName = appointment.getSession().getDoctor().getDisplayName();

        return new ConsultationChatMessageResponse(
                saved.getId(),
                appointment.getId(),
                context.user().getRole(),
                resolveSenderLabel(context.user().getRole(), true, doctorName),
                true,
                validatedContent,
                saved.getSentAt());
    }

    @Transactional(readOnly = true)
    public void authorizeStompSubscribe(
            Long authenticatedUserId,
            String role,
            Long appointmentId) {
        ParticipantContext context = authorizeParticipant(authenticatedUserId, role, appointmentId);
        Consultation consultation = consultationRepository
                .findByAppointmentId(context.appointment().getId())
                .orElseThrow(ConsultationNotStartedException::new);
        String roomStatus = resolveRoomStatus(context.appointment(), consultation);
        if ("NOT_STARTED".equals(roomStatus)) {
            throw new ConsultationNotStartedException();
        }
    }

    @Transactional(readOnly = true)
    public void authorizeStompSend(
            Long authenticatedUserId,
            String role,
            Long appointmentId) {
        ParticipantContext context = authorizeParticipant(authenticatedUserId, role, appointmentId);
        Consultation consultation = consultationRepository
                .findByAppointmentId(context.appointment().getId())
                .orElseThrow(ConsultationNotStartedException::new);
        String roomStatus = resolveRoomStatus(context.appointment(), consultation);
        if ("NOT_STARTED".equals(roomStatus)) {
            throw new ConsultationNotStartedException();
        }
        if (!"OPEN".equals(roomStatus)) {
            throw new ConsultationEndedException();
        }
    }

    private ParticipantContext authorizeParticipant(
            Long authenticatedUserId,
            String role,
            Long appointmentId) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        if (!CUSTOMER_ROLE.equals(role) && !DOCTOR_ROLE.equals(role)) {
            throw new AccessDeniedException("Access denied");
        }
        if (appointmentId == null || appointmentId <= 0) {
            throw new AppointmentNotFoundException();
        }

        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!user.isActive() || !role.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }

        Appointment appointment = appointmentRepository
                .findConsultationParticipantsByAppointmentId(appointmentId)
                .orElseThrow(AppointmentNotFoundException::new);

        boolean isParticipant;
        if (CUSTOMER_ROLE.equals(role)) {
            Long patientUserId = appointment.getPatient().getUser().getId();
            isParticipant = Objects.equals(patientUserId, authenticatedUserId);
        } else {
            Long doctorUserId = appointment.getSession().getDoctor().getUser().getId();
            isParticipant = Objects.equals(doctorUserId, authenticatedUserId);
        }

        if (!isParticipant) {
            throw new AccessDeniedException("Access denied");
        }

        if (!"ONLINE".equalsIgnoreCase(appointment.getSession().getSessionType())) {
            throw new OnlineConsultationNotApplicableException();
        }

        return new ParticipantContext(user, appointment);
    }

    private static String resolveRoomStatus(Appointment appointment, Consultation consultation) {
        if (consultation == null || consultation.getStartedAt() == null) {
            return "NOT_STARTED";
        }
        String appointmentStatus = appointment.getStatus() == null
                ? ""
                : appointment.getStatus().toUpperCase(Locale.ROOT);
        if (consultation.getEndedAt() != null
                || TERMINAL_APPOINTMENT_STATUSES.contains(appointmentStatus)) {
            return "ENDED";
        }
        return "OPEN";
    }

    private static String validateChatMessage(String rawContent) {
        if (rawContent == null) {
            throw new InvalidChatMessageException("Message is required");
        }
        String trimmed = rawContent.trim();
        if (trimmed.isEmpty()) {
            throw new InvalidChatMessageException("Message is required");
        }
        if (trimmed.length() > MAX_CHAT_MESSAGE_LENGTH) {
            throw new InvalidChatMessageException(
                    "Message must be at most " + MAX_CHAT_MESSAGE_LENGTH + " characters");
        }
        return trimmed;
    }

    private ConsultationChatMessageResponse toMessageResponse(
            ChatMessage message,
            Long currentUserId,
            String doctorName) {
        boolean fromCurrentUser = Objects.equals(message.getSender().getId(), currentUserId);
        String senderRole = message.getSender().getRole();
        String decryptedContent = personalDataEncryptionService.decrypt(message.getMessageCiphertext());

        return new ConsultationChatMessageResponse(
                message.getId(),
                message.getAppointment().getId(),
                senderRole,
                resolveSenderLabel(senderRole, fromCurrentUser, doctorName),
                fromCurrentUser,
                decryptedContent,
                message.getSentAt());
    }

    private static String resolveSenderLabel(
            String senderRole,
            boolean fromCurrentUser,
            String doctorName) {
        if (fromCurrentUser) {
            return "You";
        }
        if (DOCTOR_ROLE.equals(senderRole)) {
            return doctorName;
        }
        return "Patient";
    }

    private record ParticipantContext(User user, Appointment appointment) {
    }

    public static final class AppointmentNotFoundException extends RuntimeException {

        public AppointmentNotFoundException() {
            super("Appointment was not found");
        }
    }

    public static final class OnlineConsultationNotApplicableException extends RuntimeException {

        public OnlineConsultationNotApplicableException() {
            super("Online consultation is available only for online appointments");
        }
    }

    public static final class ConsultationNotStartedException extends RuntimeException {

        public ConsultationNotStartedException() {
            super("Consultation has not been started by the doctor yet");
        }
    }

    public static final class ConsultationEndedException extends RuntimeException {

        public ConsultationEndedException() {
            super("This consultation has ended and is now read-only");
        }
    }

    public static final class InvalidChatMessageException extends RuntimeException {

        public InvalidChatMessageException(String message) {
            super(message);
        }
    }
}
