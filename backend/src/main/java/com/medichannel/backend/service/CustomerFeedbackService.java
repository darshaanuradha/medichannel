package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerFeedbackResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerFeedbackService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final int MIN_RATING = 1;
    public static final int MAX_RATING = 5;
    public static final int MAX_COMMENT_LENGTH = 1000;

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    // Matches V2 feedback_status_check constraint ('pending', 'approved', 'rejected', 'hidden')
    private static final String INITIAL_DB_STATUS = "pending";

    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final FeedbackRepository feedbackRepository;
    private final Clock clock;

    @Autowired
    public CustomerFeedbackService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            FeedbackRepository feedbackRepository) {
        this(userRepository, appointmentRepository, feedbackRepository, Clock.system(COLOMBO_ZONE));
    }

    public CustomerFeedbackService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            FeedbackRepository feedbackRepository,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.feedbackRepository = Objects.requireNonNull(feedbackRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public CustomerFeedbackResponse getMyFeedback(Long authenticatedUserId, Long appointmentId) {
        Appointment appointment = requireOwnedAppointment(authenticatedUserId, appointmentId);
        String doctorName = appointment.getSession().getDoctor().getDisplayName();

        return feedbackRepository.findByAppointmentId(appointment.getId())
                .map(feedback -> toResponse(appointment.getId(), doctorName, feedback))
                .orElseGet(() -> new CustomerFeedbackResponse(
                        appointment.getId(),
                        doctorName,
                        false,
                        null,
                        null,
                        null,
                        null,
                        null));
    }

    @Transactional
    public CustomerFeedbackResponse submitMyFeedback(
            Long authenticatedUserId,
            Long appointmentId,
            Integer rating,
            String rawComment) {
        Appointment appointment = requireOwnedAppointment(authenticatedUserId, appointmentId);

        if (rating == null || rating < MIN_RATING || rating > MAX_RATING) {
            throw new InvalidFeedbackException("rating", "Rating must be between 1 and 5");
        }
        String normalizedComment = normalizeAndValidateComment(rawComment);

        String appointmentStatus = appointment.getStatus() == null
                ? ""
                : appointment.getStatus().toUpperCase(Locale.ROOT);
        if (!"COMPLETED".equals(appointmentStatus)) {
            throw new AppointmentNotCompletedException();
        }

        if (feedbackRepository.existsByAppointmentId(appointment.getId())) {
            throw new DuplicateFeedbackException();
        }

        Doctor doctor = appointment.getSession().getDoctor();
        OffsetDateTime createdAt = ZonedDateTime.now(clock)
                .withZoneSameInstant(COLOMBO_ZONE)
                .toOffsetDateTime();

        Feedback feedback = new Feedback();
        feedback.setAppointment(appointment);
        feedback.setDoctor(doctor);
        feedback.setRating(rating);
        feedback.setComment(normalizedComment);
        feedback.setStatus(INITIAL_DB_STATUS);
        feedback.setCreatedAt(createdAt);

        Feedback saved;
        try {
            saved = feedbackRepository.saveAndFlush(feedback);
        } catch (DataIntegrityViolationException exception) {
            throw new DuplicateFeedbackException();
        }

        return toResponse(appointment.getId(), doctor.getDisplayName(), saved);
    }

    private Appointment requireOwnedAppointment(Long authenticatedUserId, Long appointmentId) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        if (appointmentId == null || appointmentId <= 0) {
            throw new AppointmentNotFoundException();
        }

        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!user.isActive() || !CUSTOMER_ROLE.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }

        Appointment appointment = appointmentRepository
                .findConsultationParticipantsByAppointmentId(appointmentId)
                .orElseThrow(AppointmentNotFoundException::new);

        if (!Objects.equals(appointment.getPatient().getUser().getId(), authenticatedUserId)) {
            throw new AccessDeniedException("Access denied");
        }

        return appointment;
    }

    private static String normalizeAndValidateComment(String rawComment) {
        if (rawComment == null) {
            return null;
        }
        String trimmed = rawComment.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_COMMENT_LENGTH) {
            throw new InvalidFeedbackException(
                    "comment",
                    "Comment must be at most " + MAX_COMMENT_LENGTH + " characters");
        }
        return trimmed;
    }

    private static CustomerFeedbackResponse toResponse(
            Long appointmentId,
            String doctorName,
            Feedback feedback) {
        String normalizedStatus = feedback.getStatus() == null
                ? "PENDING"
                : feedback.getStatus().toUpperCase(Locale.ROOT);
        return new CustomerFeedbackResponse(
                appointmentId,
                doctorName,
                true,
                feedback.getId(),
                feedback.getRating(),
                feedback.getComment(),
                normalizedStatus,
                feedback.getCreatedAt());
    }

    public static final class AppointmentNotFoundException extends RuntimeException {

        public AppointmentNotFoundException() {
            super("Appointment was not found");
        }
    }

    public static final class AppointmentNotCompletedException extends RuntimeException {

        public AppointmentNotCompletedException() {
            super("Feedback can only be submitted after the appointment is completed");
        }
    }

    public static final class DuplicateFeedbackException extends RuntimeException {

        public DuplicateFeedbackException() {
            super("Feedback has already been submitted for this appointment");
        }
    }

    public static final class InvalidFeedbackException extends RuntimeException {

        private final String field;

        public InvalidFeedbackException(String field, String message) {
            super(message);
            this.field = field;
        }

        public String getField() {
            return field;
        }
    }
}
