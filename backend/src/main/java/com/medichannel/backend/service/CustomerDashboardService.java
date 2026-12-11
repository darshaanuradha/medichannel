package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerAppointmentSummaryResponse;
import com.medichannel.backend.dto.CustomerDashboardResponse;
import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AppointmentRepository.AppointmentHistoryProjection;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.UserRepository;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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
    private static final Set<String> TERMINAL_SESSION_STATUSES =
            Set.of("COMPLETED", "CANCELLED");

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final AppointmentRepository appointmentRepository;
    private final NotificationRepository notificationRepository;
    private final Clock clock;

    @Autowired
    public CustomerDashboardService(
            UserRepository userRepository,
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository) {
        this(
                userRepository,
                patientRepository,
                appointmentRepository,
                notificationRepository,
                Clock.system(COLOMBO_ZONE));
    }

    CustomerDashboardService(
            UserRepository userRepository,
            PatientRepository patientRepository,
            AppointmentRepository appointmentRepository,
            NotificationRepository notificationRepository,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public CustomerDashboardResponse getMyDashboard(Long authenticatedUserId) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!CUSTOMER_ROLE.equals(user.getRole())
                || user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new AccessDeniedException("Access denied");
        }

        long unreadNotifications = notificationRepository.countByUserIdAndReadFalse(authenticatedUserId);
        List<CustomerNotificationResponse> recentNotifications = notificationRepository
                .findByUserIdOrderByCreatedAtDescIdDesc(
                        authenticatedUserId, PageRequest.of(0, MAX_RECENT_NOTIFICATIONS))
                .getContent()
                .stream()
                .map(CustomerDashboardService::toNotificationResponse)
                .toList();

        Optional<Patient> patient = patientRepository.findByUserId(authenticatedUserId);
        if (patient.isEmpty()) {
            return new CustomerDashboardResponse(
                    0, 0, 0, 0, 0, unreadNotifications, List.of(), List.of(), recentNotifications);
        }

        List<AppointmentHistoryProjection> allAppointments = appointmentRepository
                .findByPatientIdOrderByBookedAtDescIdDesc(patient.get().getId(), Pageable.unpaged())
                .getContent();

        ZonedDateTime nowColombo = clock.instant().atZone(COLOMBO_ZONE);

        long totalAppointments = allAppointments.size();
        long completedAppointments = allAppointments.stream()
                .filter(item -> "COMPLETED".equals(normalized(item.getAppointmentStatus())))
                .count();
        long cancelledAppointments = allAppointments.stream()
                .filter(item -> "CANCELLED".equals(normalized(item.getAppointmentStatus())))
                .count();
        long consultedDoctors = allAppointments.stream()
                .filter(item -> !"CANCELLED".equals(normalized(item.getAppointmentStatus())))
                .map(AppointmentHistoryProjection::getDoctorId)
                .filter(Objects::nonNull)
                .distinct()
                .count();

        List<AppointmentHistoryProjection> upcomingList = allAppointments.stream()
                .filter(item -> isUpcoming(item, nowColombo))
                .sorted(Comparator
                        .comparing(AppointmentHistoryProjection::getSessionDate)
                        .thenComparing(AppointmentHistoryProjection::getStartTime)
                        .thenComparing(AppointmentHistoryProjection::getAppointmentNumber))
                .toList();

        long upcomingAppointments = upcomingList.size();

        List<CustomerAppointmentSummaryResponse> upcomingPreview = upcomingList.stream()
                .limit(MAX_PREVIEW_APPOINTMENTS)
                .map(CustomerDashboardService::toSummaryResponse)
                .toList();

        List<CustomerAppointmentSummaryResponse> recentAppointments = allAppointments.stream()
                .limit(MAX_PREVIEW_APPOINTMENTS)
                .map(CustomerDashboardService::toSummaryResponse)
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

    private static boolean isUpcoming(AppointmentHistoryProjection item, ZonedDateTime nowColombo) {
        String appointmentStatus = normalized(item.getAppointmentStatus());
        String sessionStatus = normalized(item.getSessionStatus());
        if (!ACTIVE_APPOINTMENT_STATUSES.contains(appointmentStatus)
                || TERMINAL_SESSION_STATUSES.contains(sessionStatus)) {
            return false;
        }
        if ("IN_PROGRESS".equals(sessionStatus)) {
            return true;
        }
        ZonedDateTime sessionEnd = ZonedDateTime.of(
                item.getSessionDate(), item.getEndTime(), COLOMBO_ZONE);
        return sessionEnd.isAfter(nowColombo);
    }

    private static CustomerAppointmentSummaryResponse toSummaryResponse(
            AppointmentHistoryProjection item) {
        boolean isPhysical = "PHYSICAL".equalsIgnoreCase(item.getSessionType());
        int appointmentNumber = item.getAppointmentNumber() == null ? 0 : item.getAppointmentNumber();
        int minutesPerPatient = item.getMinutesPerPatient() == null ? 0 : item.getMinutesPerPatient();
        int delayMinutes = item.getDelayMinutes() == null ? 0 : item.getDelayMinutes();

        ZonedDateTime estimated = ZonedDateTime.of(
                        item.getSessionDate(), item.getStartTime(), COLOMBO_ZONE)
                .plusMinutes((long) Math.max(0, appointmentNumber - 1) * minutesPerPatient
                        + Math.max(0, delayMinutes));

        String sessionStatus = normalized(item.getSessionStatus());
        String appointmentStatus = normalized(item.getAppointmentStatus());
        Integer nowServingNumber = "IN_PROGRESS".equals(sessionStatus)
                ? item.getCurrentAppointmentNumber()
                : null;
        Integer patientsAhead = (!ACTIVE_APPOINTMENT_STATUSES.contains(appointmentStatus)
                || TERMINAL_SESSION_STATUSES.contains(sessionStatus))
                ? null
                : ("IN_CONSULTATION".equals(appointmentStatus) ? 0 : item.getPatientsAhead());

        return new CustomerAppointmentSummaryResponse(
                item.getAppointmentId(),
                item.getBookingReference(),
                item.getSessionId(),
                item.getDoctorId(),
                item.getDoctorName(),
                item.getSpecialisationName(),
                item.getSessionDate(),
                item.getStartTime(),
                item.getEndTime(),
                normalized(item.getSessionType()),
                isPhysical ? item.getRoomNumber() : null,
                isPhysical ? item.getRoomLocation() : null,
                appointmentNumber,
                estimated.toLocalTime(),
                estimated.toOffsetDateTime(),
                item.getFee(),
                appointmentStatus,
                normalized(item.getPaymentStatus()),
                sessionStatus,
                delayMinutes,
                nowServingNumber,
                patientsAhead,
                item.getBookedAt() == null ? null : item.getBookedAt().atOffset(ZoneOffset.UTC),
                null);
    }

    private static CustomerNotificationResponse toNotificationResponse(Notification notification) {
        return new CustomerNotificationResponse(
                notification.getId(),
                notification.getNotificationType(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt());
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
