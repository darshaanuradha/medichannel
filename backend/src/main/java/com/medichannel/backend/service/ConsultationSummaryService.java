package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerConsultationSummaryResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.UserRepository;
import java.util.Locale;
import java.util.Objects;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConsultationSummaryService {

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final String DOCTOR_ROLE = "DOCTOR";

    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final ConsultationRepository consultationRepository;
    private final FeedbackRepository feedbackRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final AuditLogService auditLogService;

    public ConsultationSummaryService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            ConsultationRepository consultationRepository,
            FeedbackRepository feedbackRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            AuditLogService auditLogService) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.consultationRepository = Objects.requireNonNull(consultationRepository);
        this.feedbackRepository = Objects.requireNonNull(feedbackRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    @Transactional
    public CustomerConsultationSummaryResponse getConsultationSummary(
            Long authenticatedUserId,
            String role,
            Long appointmentId,
            String remoteAddress) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        if (!CUSTOMER_ROLE.equals(role) && !DOCTOR_ROLE.equals(role)) {
            throw new AccessDeniedException("Access denied");
        }
        if (appointmentId == null || appointmentId <= 0) {
            throw new AppointmentNotFoundException();
        }

        User actor = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!actor.isActive() || !role.equals(actor.getRole())) {
            throw new AccessDeniedException("Access denied");
        }

        Appointment appointment = appointmentRepository
                .findConsultationParticipantsByAppointmentId(appointmentId)
                .orElseThrow(AppointmentNotFoundException::new);

        Patient patient = appointment.getPatient();
        Session session = appointment.getSession();
        Doctor doctor = session.getDoctor();

        boolean isParticipant = CUSTOMER_ROLE.equals(role)
                ? Objects.equals(patient.getUser().getId(), authenticatedUserId)
                : Objects.equals(doctor.getUser().getId(), authenticatedUserId);
        if (!isParticipant) {
            throw new AccessDeniedException("Access denied");
        }

        String appointmentStatus = appointment.getStatus() == null
                ? ""
                : appointment.getStatus().toUpperCase(Locale.ROOT);
        boolean isCompleted = "COMPLETED".equals(appointmentStatus);

        if (CUSTOMER_ROLE.equals(role) && !isCompleted) {
            throw new ConsultationNotCompletedException();
        }

        Consultation consultation = consultationRepository
                .findByAppointmentId(appointment.getId())
                .orElseThrow(ConsultationNotAvailableException::new);

        if (DOCTOR_ROLE.equals(role) && !isCompleted && consultation.getStartedAt() == null) {
            throw new ConsultationNotAvailableException();
        }

        String patientFullName = decryptOptional(patient.getFullNameCiphertext());
        String diagnosis = decryptOptional(consultation.getDiagnosisCiphertext());
        String advice = decryptOptional(consultation.getAdviceCiphertext());
        String prescription = decryptOptional(consultation.getPrescriptionCiphertext());
        boolean hasFeedback = feedbackRepository.existsByAppointmentId(appointment.getId());

        // Audit record contains strictly actor, action, entity type/id, and client IP — zero clinical content
        auditLogService.recordEvent(
                actor,
                AuditLogService.ACTION_CONSULTATION_SUMMARY_VIEWED,
                AuditLogService.ENTITY_CONSULTATION,
                consultation.getId(),
                remoteAddress);

        return new CustomerConsultationSummaryResponse(
                appointment.getId(),
                appointment.getBookingReference(),
                appointment.getAppointmentNumber(),
                patientFullName,
                doctor.getDisplayName(),
                doctor.getSlmcNumber(),
                doctor.getSpecialisation().getName(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getSessionType().toUpperCase(Locale.ROOT),
                appointmentStatus,
                consultation.getStartedAt(),
                consultation.getEndedAt(),
                diagnosis,
                advice,
                prescription,
                hasFeedback);
    }

    private String decryptOptional(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return null;
        }
        return personalDataEncryptionService.decrypt(ciphertext);
    }

    public static final class AppointmentNotFoundException extends RuntimeException {

        public AppointmentNotFoundException() {
            super("Appointment was not found");
        }
    }

    public static final class ConsultationNotCompletedException extends RuntimeException {

        public ConsultationNotCompletedException() {
            super("Consultation summary is available only after the appointment is completed");
        }
    }

    public static final class ConsultationNotAvailableException extends RuntimeException {

        public ConsultationNotAvailableException() {
            super("Consultation summary has not been recorded for this appointment yet");
        }
    }
}
