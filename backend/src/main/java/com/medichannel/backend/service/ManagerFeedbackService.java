package com.medichannel.backend.service;

import com.medichannel.backend.dto.ManagerFeedbackResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.net.InetAddress;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager service for moderating customer feedback without exposing clinical data (PRIV-001 / FR-018).
 */
@Service
public class ManagerFeedbackService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> VALID_STATUSES =
            Set.of("pending", "approved", "rejected", "hidden");

    private final FeedbackRepository feedbackRepository;
    private final DoctorRepository doctorRepository;
    private final SpecialisationRepository specialisationRepository;
    private final AppointmentRepository appointmentRepository;
    private final PatientRepository patientRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final AuditLogRepository auditLogRepository;

    @Autowired(required = false)
    private Environment environment;

    public ManagerFeedbackService(
            FeedbackRepository feedbackRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            AppointmentRepository appointmentRepository,
            PatientRepository patientRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            AuditLogRepository auditLogRepository) {
        this.feedbackRepository = Objects.requireNonNull(feedbackRepository);
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerFeedbackResponse> list(
            int page,
            int size,
            String status,
            Long doctorId) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters");
        }
        if (doctorId != null && doctorId <= 0) {
            throw new InvalidRequestException(
                    "Doctor ID must be positive",
                    Map.of("doctorId", "Doctor ID must be positive"));
        }
        String normalizedStatus = normalizeStatusFilter(status);

        Page<Feedback> results = feedbackRepository.findManagerFeedback(
                normalizedStatus != null,
                normalizedStatus != null ? normalizedStatus : "",
                doctorId != null,
                doctorId != null ? doctorId : 0L,
                PageRequest.of(page, size));

        List<Feedback> items = results.getContent();
        if (items.isEmpty()) {
            return PageResponse.from(results.map(ignored -> null));
        }

        Set<Long> doctorIds = items.stream()
                .map(Feedback::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> appointmentIds = items.stream()
                .map(Feedback::getAppointmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, Doctor> doctorsById = doctorIds.isEmpty()
                ? Map.of()
                : doctorRepository.findAllById(doctorIds).stream()
                        .collect(Collectors.toMap(Doctor::getId, Function.identity()));

        Set<Long> specIds = doctorsById.values().stream()
                .map(Doctor::getSpecialisationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> specNamesById = specIds.isEmpty()
                ? Map.of()
                : specialisationRepository.findAllById(specIds).stream()
                        .collect(Collectors.toMap(Specialisation::getId, Specialisation::getName));

        Map<Long, Long> patientIdByAppointmentId = appointmentIds.isEmpty()
                ? Map.of()
                : appointmentRepository.findAllById(appointmentIds).stream()
                        .filter(appt -> appt.getPatientId() != null)
                        .collect(Collectors.toMap(Appointment::getId, Appointment::getPatientId));

        Set<Long> patientIds = Set.copyOf(patientIdByAppointmentId.values());
        Map<Long, Patient> patientsById = patientIds.isEmpty()
                ? Map.of()
                : patientRepository.findAllById(patientIds).stream()
                        .collect(Collectors.toMap(Patient::getId, Function.identity()));

        return PageResponse.from(results.map(feedback -> {
            Doctor doctor = doctorsById.get(feedback.getDoctorId());
            String doctorName = doctor != null ? doctor.getDisplayName() : "";
            String specName = doctor != null && doctor.getSpecialisationId() != null
                    ? specNamesById.getOrDefault(doctor.getSpecialisationId(), "")
                    : "";
            Long patientId = patientIdByAppointmentId.get(feedback.getAppointmentId());
            Patient patient = patientId != null ? patientsById.get(patientId) : null;
            String patientName = decryptOptional(patient != null ? patient.getFullNameCiphertext() : null);

            return new ManagerFeedbackResponse(
                    feedback.getId(),
                    feedback.getAppointmentId(),
                    feedback.getDoctorId(),
                    doctorName,
                    specName,
                    patientName,
                    feedback.getRating(),
                    feedback.getComment(),
                    feedback.getStatus(),
                    feedback.getCreatedAt());
        }));
    }

    @Transactional
    public ManagerFeedbackResponse approve(Long id, Long actorUserId, String ipAddress) {
        return moderateStatus(id, "approved", "FEEDBACK_APPROVED", actorUserId, ipAddress);
    }

    @Transactional
    public ManagerFeedbackResponse hide(Long id, Long actorUserId, String ipAddress) {
        return moderateStatus(id, "hidden", "FEEDBACK_HIDDEN", actorUserId, ipAddress);
    }

    @Transactional
    public void delete(Long id, Long actorUserId, String ipAddress) {
        Feedback feedback = feedbackRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Feedback was not found"));
        feedbackRepository.delete(feedback);
        feedbackRepository.flush();
        recordAudit(actorUserId, "FEEDBACK_DELETED", id, ipAddress);
    }

    private ManagerFeedbackResponse moderateStatus(
            Long id,
            String targetStatus,
            String auditAction,
            Long actorUserId,
            String ipAddress) {
        Feedback feedback = feedbackRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Feedback was not found"));
        feedback.setStatus(targetStatus);
        Feedback saved = feedbackRepository.saveAndFlush(feedback);
        recordAudit(actorUserId, auditAction, saved.getId(), ipAddress);
        return enrichSingle(saved);
    }

    private ManagerFeedbackResponse enrichSingle(Feedback feedback) {
        Doctor doctor = feedback.getDoctorId() != null
                ? doctorRepository.findById(feedback.getDoctorId()).orElse(null)
                : null;
        String doctorName = doctor != null ? doctor.getDisplayName() : "";
        String specName = doctor != null && doctor.getSpecialisationId() != null
                ? specialisationRepository.findById(doctor.getSpecialisationId())
                        .map(Specialisation::getName)
                        .orElse("")
                : "";
        Patient patient = feedback.getAppointmentId() != null
                ? appointmentRepository.findById(feedback.getAppointmentId())
                        .map(Appointment::getPatientId)
                        .flatMap(patientRepository::findById)
                        .orElse(null)
                : null;
        String patientName = decryptOptional(patient != null ? patient.getFullNameCiphertext() : null);

        return new ManagerFeedbackResponse(
                feedback.getId(),
                feedback.getAppointmentId(),
                feedback.getDoctorId(),
                doctorName,
                specName,
                patientName,
                feedback.getRating(),
                feedback.getComment(),
                feedback.getStatus(),
                feedback.getCreatedAt());
    }

    private String decryptOptional(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return null;
        }
        if (ciphertext.startsWith("dev-seed:") && isDevProfileActive()) {
            return ciphertext.substring("dev-seed:".length());
        }
        return personalDataEncryptionService.decrypt(ciphertext);
    }

    private boolean isDevProfileActive() {
        return environment != null && environment.acceptsProfiles(Profiles.of("dev"));
    }

    private void recordAudit(
            Long actorUserId,
            String action,
            Long feedbackId,
            String ipAddress) {
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(actorUserId);
        auditLog.setAction(action);
        auditLog.setEntityType("FEEDBACK");
        auditLog.setEntityId(feedbackId);
        auditLog.setIpAddress(parseIpLiteral(ipAddress));
        auditLogRepository.saveAndFlush(auditLog);
    }

    private static InetAddress parseIpLiteral(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(ipAddress.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toLowerCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(normalized)) {
            throw new InvalidRequestException(
                    "Invalid feedback status",
                    Map.of("status", "Status must be PENDING, APPROVED, HIDDEN, or REJECTED"));
        }
        return normalized;
    }
}
