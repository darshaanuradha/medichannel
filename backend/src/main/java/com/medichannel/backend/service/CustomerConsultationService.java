package com.medichannel.backend.service;

import com.medichannel.backend.dto.CreateFeedbackRequest;
import com.medichannel.backend.dto.CustomerChatHistoryResponse;
import com.medichannel.backend.dto.CustomerChatMessageResponse;
import com.medichannel.backend.dto.CustomerConsultationSummaryResponse;
import com.medichannel.backend.dto.CustomerFeedbackResponse;
import com.medichannel.backend.dto.SendChatMessageRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.ChatMessage;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.exception.AppointmentNotFoundException;
import com.medichannel.backend.exception.BookingConflictException;
import com.medichannel.backend.exception.PatientProfileMissingException;
import com.medichannel.backend.exception.SessionNotFoundException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.ChatMessageRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SessionRepository.SessionDetailsProjection;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class CustomerConsultationService {

    private final PatientRepository patientRepository;
    private final AppointmentRepository appointmentRepository;
    private final SessionRepository sessionRepository;
    private final ConsultationRepository consultationRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final FeedbackRepository feedbackRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final ClinicalEncryptionService clinicalEncryptionService;
    private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;
    private final ObjectProvider<AuditLogRepository> auditLogRepositoryProvider;
    private final Clock clock;

    @Autowired
    public CustomerConsultationService(
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository,
            SessionRepository sessionRepository,
            ConsultationRepository consultationRepository,
            ChatMessageRepository chatMessageRepository,
            FeedbackRepository feedbackRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            ClinicalEncryptionService clinicalEncryptionService,
            ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider,
            ObjectProvider<AuditLogRepository> auditLogRepositoryProvider) {
        this(
                patientRepository,
                appointmentRepository,
                sessionRepository,
                consultationRepository,
                chatMessageRepository,
                feedbackRepository,
                personalDataEncryptionService,
                clinicalEncryptionService,
                messagingTemplateProvider,
                auditLogRepositoryProvider,
                Clock.systemUTC());
    }

    CustomerConsultationService(
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository,
            SessionRepository sessionRepository,
            ConsultationRepository consultationRepository,
            ChatMessageRepository chatMessageRepository,
            FeedbackRepository feedbackRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            ClinicalEncryptionService clinicalEncryptionService,
            ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider,
            Clock clock) {
        this(
                patientRepository,
                appointmentRepository,
                sessionRepository,
                consultationRepository,
                chatMessageRepository,
                feedbackRepository,
                personalDataEncryptionService,
                clinicalEncryptionService,
                messagingTemplateProvider,
                null,
                clock);
    }

    CustomerConsultationService(
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository,
            SessionRepository sessionRepository,
            ConsultationRepository consultationRepository,
            ChatMessageRepository chatMessageRepository,
            FeedbackRepository feedbackRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            ClinicalEncryptionService clinicalEncryptionService,
            ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider,
            ObjectProvider<AuditLogRepository> auditLogRepositoryProvider,
            Clock clock) {
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.consultationRepository = Objects.requireNonNull(consultationRepository);
        this.chatMessageRepository = Objects.requireNonNull(chatMessageRepository);
        this.feedbackRepository = Objects.requireNonNull(feedbackRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.clinicalEncryptionService = Objects.requireNonNull(clinicalEncryptionService);
        this.messagingTemplateProvider = Objects.requireNonNull(messagingTemplateProvider);
        this.auditLogRepositoryProvider = auditLogRepositoryProvider;
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public CustomerConsultationSummaryResponse getConsultationSummary(
            Long authenticatedUserId,
            Long appointmentId) {
        Appointment appointment = loadOwnedAppointment(authenticatedUserId, appointmentId);
        SessionDetailsProjection details = sessionRepository.findDetailsById(appointment.getSessionId())
                .orElseThrow(SessionNotFoundException::new);
        Consultation consultation = consultationRepository.findByAppointmentId(appointmentId)
                .orElse(null);

        boolean consultationRecorded = consultation != null;
        if (consultationRecorded && consultation.getId() != null && auditLogRepositoryProvider != null) {
            AuditLogRepository auditRepo = auditLogRepositoryProvider.getIfAvailable();
            if (auditRepo != null) {
                AuditLog entry = new AuditLog();
                entry.setUserId(authenticatedUserId);
                entry.setAction("CONSULTATION_OPENED");
                entry.setEntityType("CONSULTATION");
                entry.setEntityId(consultation.getId());
                entry.setIpAddress(com.medichannel.backend.security.ClientIpResolver.resolveCurrentRequestIp());
                auditRepo.save(entry);
            }
        }
        return new CustomerConsultationSummaryResponse(
                appointment.getId(),
                appointment.getSessionId(),
                appointment.getBookingReference(),
                appointment.getAppointmentNumber(),
                appointment.getStatus(),
                details.getSessionDate(),
                details.getStartTime(),
                details.getEndTime(),
                details.getSessionType(),
                details.getDoctorName(),
                details.getSpecialisationName(),
                decryptPersonalOptional(appointment.getReasonCiphertext()),
                consultationRecorded,
                consultationRecorded
                        ? decryptClinicalOptional(
                                consultation.getDiagnosisCiphertext(),
                                noteContext(appointment.getId(), "diagnosis"))
                        : null,
                consultationRecorded
                        ? decryptClinicalOptional(
                                consultation.getAdviceCiphertext(),
                                noteContext(appointment.getId(), "advice"))
                        : null,
                consultationRecorded
                        ? decryptClinicalOptional(
                                consultation.getPrescriptionCiphertext(),
                                noteContext(appointment.getId(), "prescription"))
                        : null,
                consultationRecorded ? consultation.getStartedAt() : null,
                consultationRecorded ? consultation.getEndedAt() : null);
    }

    @Transactional(readOnly = true)
    public CustomerChatHistoryResponse getChatMessages(
            Long authenticatedUserId,
            Long appointmentId) {
        Appointment appointment = loadOwnedAppointment(authenticatedUserId, appointmentId);
        Session session = sessionRepository.findById(appointment.getSessionId())
                .orElseThrow(SessionNotFoundException::new);
        if (!"ONLINE".equals(session.getSessionType())) {
            throw new BookingConflictException("Chat is available only for online consultations");
        }
        String status = appointment.getStatus();
        if (!"IN_CONSULTATION".equals(status) && !"COMPLETED".equals(status)) {
            throw new BookingConflictException(
                    "The online consultation room opens only when the doctor starts your appointment");
        }

        boolean canSendMessages = "IN_CONSULTATION".equals(status);
        List<CustomerChatMessageResponse> messages = chatMessageRepository
                .findByAppointmentIdOrderBySentAtAscIdAsc(appointmentId)
                .stream()
                .map(msg -> toMessageResponse(msg, authenticatedUserId))
                .toList();

        return new CustomerChatHistoryResponse(
                appointment.getId(),
                appointment.getStatus(),
                canSendMessages,
                messages);
    }

    @Transactional
    public CustomerChatMessageResponse sendChatMessage(
            Long authenticatedUserId,
            Long appointmentId,
            SendChatMessageRequest request) {
        Appointment appointment = loadOwnedAppointmentForUpdate(authenticatedUserId, appointmentId);
        Session session = sessionRepository.findById(appointment.getSessionId())
                .orElseThrow(SessionNotFoundException::new);
        if (!"ONLINE".equals(session.getSessionType())) {
            throw new BookingConflictException("Chat is available only for online consultations");
        }
        if (!"IN_CONSULTATION".equals(appointment.getStatus())) {
            throw new BookingConflictException(
                    "Consultation chat is only active while the appointment is in consultation");
        }

        String encryptedMessage = clinicalEncryptionService.encrypt(
                request.message(), chatContext(appointment.getId(), authenticatedUserId));
        OffsetDateTime sentAt = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        ChatMessage saved = chatMessageRepository.saveAndFlush(
                new ChatMessage(appointment.getId(), authenticatedUserId, encryptedMessage, sentAt));

        CustomerChatMessageResponse response = new CustomerChatMessageResponse(
                saved.getId(),
                "CUSTOMER",
                true,
                request.message(),
                saved.getSentAt());

        Map<String, Object> broadcastPayload = new LinkedHashMap<>();
        broadcastPayload.put("id", saved.getId());
        broadcastPayload.put("appointmentId", appointmentId);
        broadcastPayload.put("senderUserId", authenticatedUserId);
        broadcastPayload.put("senderRole", "CUSTOMER");
        broadcastPayload.put("message", request.message());
        broadcastPayload.put("sentAt", saved.getSentAt());
        publishAfterCommit("/topic/consultations/" + appointmentId + "/messages", broadcastPayload);

        return response;
    }

    @Transactional(readOnly = true)
    public CustomerFeedbackResponse getFeedback(
            Long authenticatedUserId,
            Long appointmentId) {
        loadOwnedAppointment(authenticatedUserId, appointmentId);
        Feedback feedback = feedbackRepository.findByAppointmentId(appointmentId)
                .orElseThrow(FeedbackNotFoundException::new);
        return toFeedbackResponse(feedback);
    }

    @Transactional
    public CustomerFeedbackResponse submitFeedback(
            Long authenticatedUserId,
            Long appointmentId,
            CreateFeedbackRequest request) {
        Appointment appointment = loadOwnedAppointmentForUpdate(authenticatedUserId, appointmentId);
        if (!"COMPLETED".equals(appointment.getStatus())) {
            throw new BookingConflictException(
                    "Feedback can only be submitted after the consultation is completed");
        }
        if (feedbackRepository.existsByAppointmentId(appointmentId)) {
            throw new BookingConflictException(
                    "Feedback has already been submitted for this appointment");
        }

        Session session = sessionRepository.findById(appointment.getSessionId())
                .orElseThrow(SessionNotFoundException::new);

        OffsetDateTime createdAt = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        Feedback saved = feedbackRepository.saveAndFlush(new Feedback(
                appointment.getId(),
                session.getDoctorId(),
                request.rating(),
                request.comment(),
                "pending",
                createdAt));

        return toFeedbackResponse(saved);
    }

    private Appointment loadOwnedAppointment(Long authenticatedUserId, Long appointmentId) {
        Patient patient = patientRepository.findByUserId(authenticatedUserId)
                .orElseThrow(PatientProfileMissingException::new);
        return appointmentRepository.findByIdAndPatientId(appointmentId, patient.getId())
                .orElseThrow(AppointmentNotFoundException::new);
    }

    private Appointment loadOwnedAppointmentForUpdate(Long authenticatedUserId, Long appointmentId) {
        Patient patient = patientRepository.findByUserId(authenticatedUserId)
                .orElseThrow(PatientProfileMissingException::new);
        return appointmentRepository.findByIdAndPatientIdForUpdate(appointmentId, patient.getId())
                .orElseThrow(AppointmentNotFoundException::new);
    }

    private String decryptPersonalOptional(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return null;
        }
        return personalDataEncryptionService.decrypt(ciphertext);
    }

    private String decryptClinicalOptional(String ciphertext, String context) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return null;
        }
        if (ciphertext.startsWith("v2:")) {
            return clinicalEncryptionService.decrypt(ciphertext, context);
        }
        if (ciphertext.startsWith("v1:")) {
            return personalDataEncryptionService.decrypt(ciphertext);
        }
        return clinicalEncryptionService.decrypt(ciphertext, context);
    }

    private CustomerChatMessageResponse toMessageResponse(ChatMessage msg, Long currentUserId) {
        boolean ownMessage = Objects.equals(msg.getSenderUserId(), currentUserId);
        String decrypted;
        try {
            decrypted = decryptClinicalOptional(
                    msg.getMessageCiphertext(),
                    chatContext(msg.getAppointmentId(), msg.getSenderUserId()));
        } catch (IllegalArgumentException | IllegalStateException failure) {
            decrypted = "[message unavailable]";
        }
        return new CustomerChatMessageResponse(
                msg.getId(),
                ownMessage ? "CUSTOMER" : "DOCTOR",
                ownMessage,
                decrypted,
                msg.getSentAt());
    }

    private void publishAfterCommit(String destination, Object payload) {
        SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
        if (template == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    template.convertAndSend(destination, payload);
                }
            });
        } else {
            template.convertAndSend(destination, payload);
        }
    }

    private static String noteContext(long appointmentId, String field) {
        return "consultation:" + appointmentId + ":" + field;
    }

    private static String chatContext(long appointmentId, long senderUserId) {
        return "chat:" + appointmentId + ":" + senderUserId;
    }

    private static CustomerFeedbackResponse toFeedbackResponse(Feedback feedback) {
        return new CustomerFeedbackResponse(
                feedback.getId(),
                feedback.getAppointmentId(),
                feedback.getRating(),
                feedback.getComment(),
                feedback.getStatus(),
                feedback.getCreatedAt());
    }

    public static final class FeedbackNotFoundException extends RuntimeException {

        public FeedbackNotFoundException() {
            super("Feedback has not been submitted yet");
        }
    }
}
