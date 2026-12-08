package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerAppointmentSummaryResponse;
import com.medichannel.backend.dto.CustomerDashboardResponse;
import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerDashboardService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final int MAX_PREVIEW_APPOINTMENTS = 5;
    public static final int MAX_RECENT_NOTIFICATIONS = 3;

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final Set<String> ACTIVE_APPOINTMENT_STATUSES =
            Set.of("BOOKED", "ARRIVED", "IN_CONSULTATION");
    private static final Set<String> WAITING_APPOINTMENT_STATUSES =
            Set.of("BOOKED", "ARRIVED");
    private static final Set<String> TERMINAL_SESSION_STATUSES =
            Set.of("COMPLETED", "CANCELLED");

    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final NotificationRepository notificationRepository;
    private final Clock clock;

    @Autowired
    public CustomerDashboardService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository) {
        this(
                userRepository,
                appointmentRepository,
                notificationRepository,
                Clock.system(COLOMBO_ZONE));
    }

    public CustomerDashboardService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public CustomerDashboardResponse getMyDashboard(Long authenticatedUserId) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!user.isActive() || !CUSTOMER_ROLE.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }

        ZonedDateTime nowColombo = ZonedDateTime.now(clock).withZoneSameInstant(COLOMBO_ZONE);
        List<Appointment> allAppointments =
                appointmentRepository.findAllDetailedByPatientUserId(authenticatedUserId);

        long totalAppointments = allAppointments.size();
        long upcomingAppointments = allAppointments.stream()
                .filter(appointment -> isUpcoming(appointment, nowColombo))
                .count();
        long completedAppointments = allAppointments.stream()
                .filter(appointment -> "COMPLETED".equalsIgnoreCase(appointment.getStatus()))
                .count();
        long cancelledAppointments = allAppointments.stream()
                .filter(appointment -> "CANCELLED".equalsIgnoreCase(appointment.getStatus()))
                .count();
        long consultedDoctors = allAppointments.stream()
                .filter(appointment -> "COMPLETED".equalsIgnoreCase(appointment.getStatus()))
                .map(appointment -> appointment.getSession().getDoctor().getId())
                .distinct()
                .count();

        List<CustomerAppointmentSummaryResponse> upcomingPreview = allAppointments.stream()
                .filter(appointment -> isUpcoming(appointment, nowColombo))
                .sorted(Comparator
                        .comparing((Appointment a) -> a.getSession().getSessionDate())
                        .thenComparing(a -> a.getSession().getStartTime())
                        .thenComparingInt(Appointment::getAppointmentNumber))
                .limit(MAX_PREVIEW_APPOINTMENTS)
                .map(this::toSummaryResponse)
                .toList();

        List<CustomerAppointmentSummaryResponse> recentAppointments = allAppointments.stream()
                .sorted(Comparator
                        .comparing(Appointment::getBookedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Appointment::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_PREVIEW_APPOINTMENTS)
                .map(this::toSummaryResponse)
                .toList();

        long unreadNotifications =
                notificationRepository.countByUserIdAndReadFalse(authenticatedUserId);
        List<CustomerNotificationResponse> recentNotifications = notificationRepository
                .findByUserIdOrderByCreatedAtDescIdDesc(
                        authenticatedUserId, PageRequest.of(0, MAX_RECENT_NOTIFICATIONS))
                .getContent()
                .stream()
                .map(CustomerDashboardService::toNotificationResponse)
                .toList();

        return new CustomerDashboardResponse(
                totalAppointments,
                upcomingAppointments,
                completedAppointments,
                cancelledAppointments,
                consultedDoctors,
                unreadNotifications,
                upcomingPreview,
                recentAppointments,
                recentNotifications);
    }

    private static boolean isUpcoming(Appointment appointment, ZonedDateTime nowColombo) {
        String appointmentStatus = appointment.getStatus() == null
                ? ""
                : appointment.getStatus().toUpperCase(Locale.ROOT);
        if (!ACTIVE_APPOINTMENT_STATUSES.contains(appointmentStatus)) {
            return false;
        }

        Session session = appointment.getSession();
        String sessionStatus = session.getStatus() == null
                ? ""
                : session.getStatus().toUpperCase(Locale.ROOT);
        if (TERMINAL_SESSION_STATUSES.contains(sessionStatus)) {
            return false;
        }
        if ("IN_PROGRESS".equals(sessionStatus)) {
            return true;
        }

        ZonedDateTime sessionEnd = ZonedDateTime.of(
                session.getSessionDate(), session.getEndTime(), COLOMBO_ZONE);
        return sessionEnd.isAfter(nowColombo);
    }

    private CustomerAppointmentSummaryResponse toSummaryResponse(Appointment appointment) {
        Session session = appointment.getSession();
        Doctor doctor = session.getDoctor();
        Specialisation specialisation = doctor.getSpecialisation();
        boolean isPhysical = "PHYSICAL".equalsIgnoreCase(session.getSessionType());
        Room room = isPhysical ? session.getRoom() : null;
        ZonedDateTime estimated = computeEstimatedTime(session, appointment.getAppointmentNumber());
        QueueState queueState = computeQueueState(appointment, session);

        return new CustomerAppointmentSummaryResponse(
                appointment.getId(),
                appointment.getBookingReference(),
                session.getId(),
                doctor.getId(),
                doctor.getDisplayName(),
                specialisation.getName(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getSessionType().toUpperCase(Locale.ROOT),
                room != null ? room.getRoomNumber() : null,
                room != null ? room.getLocation() : null,
                appointment.getAppointmentNumber(),
                estimated.toLocalTime(),
                estimated.toOffsetDateTime(),
                session.getFee(),
                appointment.getStatus().toUpperCase(Locale.ROOT),
                appointment.getPaymentStatus().toUpperCase(Locale.ROOT),
                session.getStatus().toUpperCase(Locale.ROOT),
                session.getDelayMinutes(),
                queueState.nowServingNumber(),
                queueState.patientsAhead(),
                appointment.getBookedAt(),
                appointment.getCancelledAt());
    }

    private QueueState computeQueueState(Appointment appointment, Session session) {
        String sessionStatus = session.getStatus() == null
                ? ""
                : session.getStatus().toUpperCase(Locale.ROOT);
        String appointmentStatus = appointment.getStatus() == null
                ? ""
                : appointment.getStatus().toUpperCase(Locale.ROOT);

        Integer nowServingNumber = "IN_PROGRESS".equals(sessionStatus)
                ? session.getCurrentAppointmentNumber()
                : null;

        if (!ACTIVE_APPOINTMENT_STATUSES.contains(appointmentStatus)
                || TERMINAL_SESSION_STATUSES.contains(sessionStatus)) {
            return new QueueState(nowServingNumber, null);
        }

        if ("IN_CONSULTATION".equals(appointmentStatus)) {
            return new QueueState(nowServingNumber, 0);
        }

        int afterNumber = nowServingNumber != null ? Math.max(0, nowServingNumber) : 0;
        if (appointment.getAppointmentNumber() <= afterNumber) {
            return new QueueState(nowServingNumber, 0);
        }

        long waitingAhead = appointmentRepository.countWaitingPatientsBetween(
                session.getId(),
                WAITING_APPOINTMENT_STATUSES,
                afterNumber,
                appointment.getAppointmentNumber());

        return new QueueState(nowServingNumber, (int) Math.max(0, waitingAhead));
    }

    private static ZonedDateTime computeEstimatedTime(Session session, int appointmentNumber) {
        ZonedDateTime sessionStart = ZonedDateTime.of(
                session.getSessionDate(), session.getStartTime(), COLOMBO_ZONE);
        long offsetMinutes = (long) Math.max(0, appointmentNumber - 1) * session.getMinutesPerPatient()
                + Math.max(0, session.getDelayMinutes());
        return sessionStart.plusMinutes(offsetMinutes);
    }

    private static CustomerNotificationResponse toNotificationResponse(Notification notification) {
        return new CustomerNotificationResponse(
                notification.getId(),
                notification.getNotificationType(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt());
    }

    private record QueueState(Integer nowServingNumber, Integer patientsAhead) {
    }
}
