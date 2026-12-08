package com.medichannel.backend.service;

import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.event.UserNotificationEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.NotificationRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationDeliveryService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final int THREE_NUMBERS_AWAY_OFFSET = 3;

    public static final String TYPE_APPOINTMENT_CALLED = "APPOINTMENT_CALLED";
    public static final String TYPE_THREE_NUMBERS_AWAY = "THREE_NUMBERS_AWAY";
    public static final String TYPE_SESSION_DELAYED = "SESSION_DELAYED";
    public static final String TYPE_SESSION_CANCELLED = "SESSION_CANCELLED";
    public static final String TYPE_CONSULTATION_STARTED = "CONSULTATION_STARTED";

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final Set<String> ACTIVE_QUEUE_STATUSES =
            Set.of("BOOKED", "ARRIVED", "IN_CONSULTATION");
    private static final Set<String> WAITING_QUEUE_STATUSES =
            Set.of("BOOKED", "ARRIVED");
    private static final Set<String> TERMINAL_STATUSES =
            Set.of("CANCELLED", "COMPLETED", "NO_SHOW");

    private final AppointmentRepository appointmentRepository;
    private final NotificationRepository notificationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Autowired
    public NotificationDeliveryService(
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository,
            ApplicationEventPublisher eventPublisher) {
        this(
                appointmentRepository,
                notificationRepository,
                eventPublisher,
                Clock.system(COLOMBO_ZONE));
    }

    public NotificationDeliveryService(
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
        this.eventPublisher = Objects.requireNonNull(eventPublisher);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public List<Notification> notifyQueueProgressed(Long sessionId, int nowServingNumber) {
        if (sessionId == null || sessionId <= 0 || nowServingNumber <= 0) {
            return List.of();
        }

        List<Appointment> activeAppointments = appointmentRepository
                .findBySessionIdAndStatusInWithRecipients(sessionId, ACTIVE_QUEUE_STATUSES);

        int threeAwayNumber = nowServingNumber + THREE_NUMBERS_AWAY_OFFSET;
        List<Notification> delivered = new ArrayList<>();

        for (Appointment appointment : activeAppointments) {
            int number = appointment.getAppointmentNumber();
            String status = appointment.getStatus() == null
                    ? ""
                    : appointment.getStatus().toUpperCase(Locale.ROOT);
            String doctorName = doctorDisplayName(appointment.getSession());

            if (number == nowServingNumber) {
                String message = "It is now your turn for appointment #" + number
                        + " (" + appointment.getBookingReference() + ") with " + doctorName
                        + ". Please proceed to your consultation.";
                deliverIfEligible(appointment.getPatient().getUser(), TYPE_APPOINTMENT_CALLED, message)
                        .ifPresent(delivered::add);
            } else if (number == threeAwayNumber && WAITING_QUEUE_STATUSES.contains(status)) {
                String message = "Your appointment #" + number
                        + " (" + appointment.getBookingReference() + ") with " + doctorName
                        + " is 3 numbers away (now serving #" + nowServingNumber
                        + "). Please be ready.";
                deliverIfEligible(appointment.getPatient().getUser(), TYPE_THREE_NUMBERS_AWAY, message)
                        .ifPresent(delivered::add);
            }
        }

        return delivered;
    }

    @Transactional
    public List<Notification> notifySessionDelayed(Long sessionId, int delayMinutes) {
        if (sessionId == null || sessionId <= 0 || delayMinutes <= 0) {
            return List.of();
        }

        List<Appointment> affectedAppointments = appointmentRepository
                .findBySessionIdAndStatusInWithRecipients(sessionId, ACTIVE_QUEUE_STATUSES);

        List<Notification> delivered = new ArrayList<>();
        for (Appointment appointment : affectedAppointments) {
            Session session = appointment.getSession();
            String doctorName = doctorDisplayName(session);
            String message = "Your session with " + doctorName
                    + " on " + session.getSessionDate()
                    + " for appointment #" + appointment.getAppointmentNumber()
                    + " (" + appointment.getBookingReference() + ") is delayed by "
                    + delayMinutes + " minute" + (delayMinutes == 1 ? "" : "s") + ".";
            deliverIfEligible(appointment.getPatient().getUser(), TYPE_SESSION_DELAYED, message)
                    .ifPresent(delivered::add);
        }

        return delivered;
    }

    @Transactional
    public List<Notification> notifySessionCancelled(Long sessionId) {
        if (sessionId == null || sessionId <= 0) {
            return List.of();
        }

        List<Appointment> affectedAppointments = appointmentRepository
                .findBySessionIdAndStatusInWithRecipients(sessionId, ACTIVE_QUEUE_STATUSES);

        List<Notification> delivered = new ArrayList<>();
        for (Appointment appointment : affectedAppointments) {
            Session session = appointment.getSession();
            String doctorName = doctorDisplayName(session);
            String message = "Your session with " + doctorName
                    + " on " + session.getSessionDate()
                    + " for appointment #" + appointment.getAppointmentNumber()
                    + " (" + appointment.getBookingReference() + ") has been cancelled.";
            deliverIfEligible(appointment.getPatient().getUser(), TYPE_SESSION_CANCELLED, message)
                    .ifPresent(delivered::add);
        }

        return delivered;
    }

    @Transactional
    public Optional<Notification> notifyConsultationStarted(Long appointmentId) {
        if (appointmentId == null || appointmentId <= 0) {
            return Optional.empty();
        }

        Optional<Appointment> appointmentOpt =
                appointmentRepository.findConsultationParticipantsByAppointmentId(appointmentId);
        if (appointmentOpt.isEmpty()) {
            return Optional.empty();
        }

        Appointment appointment = appointmentOpt.get();
        Session session = appointment.getSession();
        String status = appointment.getStatus() == null
                ? ""
                : appointment.getStatus().toUpperCase(Locale.ROOT);
        if (TERMINAL_STATUSES.contains(status)
                || !"ONLINE".equalsIgnoreCase(session.getSessionType())) {
            return Optional.empty();
        }

        String doctorName = doctorDisplayName(session);
        String message = doctorName + " has started your online consultation for appointment #"
                + appointment.getAppointmentNumber()
                + " (" + appointment.getBookingReference() + "). You may join now.";
        return deliverIfEligible(
                appointment.getPatient().getUser(), TYPE_CONSULTATION_STARTED, message);
    }

    private Optional<Notification> deliverIfEligible(
            User recipient,
            String notificationType,
            String message) {
        if (recipient == null
                || recipient.getId() == null
                || !recipient.isActive()
                || !CUSTOMER_ROLE.equals(recipient.getRole())) {
            return Optional.empty();
        }

        // Idempotent deduplication: retries/reconnects never create duplicate rows or live spam
        Optional<Notification> existing = notificationRepository
                .findFirstByUserIdAndNotificationTypeAndMessage(
                        recipient.getId(), notificationType, message);
        if (existing.isPresent()) {
            return existing;
        }

        OffsetDateTime now = ZonedDateTime.now(clock)
                .withZoneSameInstant(COLOMBO_ZONE)
                .toOffsetDateTime();

        Notification notification = new Notification();
        notification.setUser(recipient);
        notification.setNotificationType(notificationType);
        notification.setMessage(message);
        notification.setRead(false);
        notification.setCreatedAt(now);

        Notification saved = notificationRepository.saveAndFlush(notification);
        eventPublisher.publishEvent(new UserNotificationEvent(
                recipient.getId(),
                saved.getId(),
                saved.getNotificationType(),
                saved.getMessage()));
        return Optional.of(saved);
    }

    private static String doctorDisplayName(Session session) {
        if (session != null
                && session.getDoctor() != null
                && session.getDoctor().getDisplayName() != null
                && !session.getDoctor().getDisplayName().isBlank()) {
            return session.getDoctor().getDisplayName();
        }
        return "your doctor";
    }
}
