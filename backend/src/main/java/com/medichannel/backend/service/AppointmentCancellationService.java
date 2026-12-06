package com.medichannel.backend.service;

import com.medichannel.backend.dto.AppointmentCancellationResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.event.SessionAvailabilityChangedEvent;
import com.medichannel.backend.event.UserNotificationEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentCancellationService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final String CANCELLABLE_APPOINTMENT_STATUS = "BOOKED";
    private static final String CANCELLED_STATUS = "CANCELLED";
    private static final String UNPAID_STATUS = "PENDING";
    private static final Set<String> CANCELLABLE_SESSION_STATUSES = Set.of("SCHEDULED", "OPEN");
    private static final long CANCELLATION_CUTOFF_HOURS = 3L;
    private static final String CANCELLED_NOTIFICATION_TYPE = "APPOINTMENT_CANCELLED";

    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final NotificationRepository notificationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Autowired
    public AppointmentCancellationService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository,
            ApplicationEventPublisher eventPublisher) {
        this(
                userRepository,
                appointmentRepository,
                notificationRepository,
                eventPublisher,
                Clock.system(COLOMBO_ZONE));
    }

    public AppointmentCancellationService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
        this.eventPublisher = Objects.requireNonNull(eventPublisher);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public AppointmentCancellationResponse cancelMyAppointment(
            Long authenticatedUserId,
            Long appointmentId) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        if (appointmentId == null || appointmentId <= 0) {
            throw new AppointmentNotFoundException();
        }

        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(AppointmentNotFoundException::new);
        if (!user.isActive() || !CUSTOMER_ROLE.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }

        Appointment appointment = appointmentRepository
                .findByIdAndPatientUserIdForUpdate(appointmentId, authenticatedUserId)
                .orElseThrow(AppointmentNotFoundException::new);

        String currentStatus = appointment.getStatus() == null
                ? ""
                : appointment.getStatus().toUpperCase(Locale.ROOT);
        if (CANCELLED_STATUS.equals(currentStatus)) {
            throw new CancellationNotAllowedException("This appointment is already cancelled");
        }
        if (!CANCELLABLE_APPOINTMENT_STATUS.equals(currentStatus)) {
            throw new CancellationNotAllowedException("This appointment can no longer be cancelled");
        }

        String paymentStatus = appointment.getPaymentStatus() == null
                ? ""
                : appointment.getPaymentStatus().toUpperCase(Locale.ROOT);
        if (!UNPAID_STATUS.equals(paymentStatus)) {
            throw new PaidAppointmentCancellationException();
        }

        Session session = appointment.getSession();
        String sessionStatus = session.getStatus() == null
                ? ""
                : session.getStatus().toUpperCase(Locale.ROOT);
        if (!CANCELLABLE_SESSION_STATUSES.contains(sessionStatus)) {
            throw new CancellationNotAllowedException(
                    "Appointments cannot be cancelled once the session has started or closed");
        }

        ZonedDateTime nowColombo = ZonedDateTime.now(clock).withZoneSameInstant(COLOMBO_ZONE);
        ZonedDateTime sessionStartColombo = ZonedDateTime.of(
                session.getSessionDate(), session.getStartTime(), COLOMBO_ZONE);
        ZonedDateTime cancellationDeadline = sessionStartColombo.minusHours(CANCELLATION_CUTOFF_HOURS);

        if (nowColombo.isAfter(cancellationDeadline)) {
            throw new CancellationWindowClosedException();
        }

        // BR-03 & BR-11: Retain appointment record and preserve non-reused appointment number.
        OffsetDateTime cancelledAt = nowColombo.toOffsetDateTime();
        appointment.setStatus(CANCELLED_STATUS);
        appointment.setCancelledAt(cancelledAt);
        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        String doctorName = session.getDoctor() != null
                ? session.getDoctor().getDisplayName()
                : "your doctor";
        String notificationMessage = "Your appointment #" + saved.getAppointmentNumber()
                + " (" + saved.getBookingReference() + ") with " + doctorName
                + " on " + session.getSessionDate() + " has been cancelled.";

        Notification notification = new Notification();
        notification.setUser(user);
        notification.setNotificationType(CANCELLED_NOTIFICATION_TYPE);
        notification.setMessage(notificationMessage);
        notification.setRead(false);
        notification.setCreatedAt(cancelledAt);
        Notification savedNotification = notificationRepository.saveAndFlush(notification);

        int numbersRemaining = Math.max(
                0, session.getMaxPatients() - Math.max(0, session.getNextAppointmentNumber() - 1));
        eventPublisher.publishEvent(new SessionAvailabilityChangedEvent(
                session.getId(), numbersRemaining, session.getMaxPatients()));
        eventPublisher.publishEvent(new UserNotificationEvent(
                user.getId(),
                savedNotification.getId(),
                savedNotification.getNotificationType(),
                savedNotification.getMessage()));

        return new AppointmentCancellationResponse(
                saved.getId(),
                saved.getBookingReference(),
                session.getId(),
                saved.getAppointmentNumber(),
                saved.getStatus(),
                saved.getPaymentStatus(),
                saved.getCancelledAt());
    }

    public static final class AppointmentNotFoundException extends RuntimeException {

        public AppointmentNotFoundException() {
            super("Appointment was not found");
        }
    }

    public static final class PaidAppointmentCancellationException extends RuntimeException {

        public PaidAppointmentCancellationException() {
            super("Paid appointments cannot be cancelled online");
        }
    }

    public static final class CancellationWindowClosedException extends RuntimeException {

        public CancellationWindowClosedException() {
            super("Appointments can only be cancelled until 3 hours before the session");
        }
    }

    public static final class CancellationNotAllowedException extends RuntimeException {

        public CancellationNotAllowedException(String message) {
            super(message);
        }
    }
}
