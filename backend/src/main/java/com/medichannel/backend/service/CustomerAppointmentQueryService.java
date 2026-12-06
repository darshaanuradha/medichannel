package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerAppointmentDetailResponse;
import com.medichannel.backend.dto.CustomerAppointmentPageResponse;
import com.medichannel.backend.dto.CustomerAppointmentSummaryResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerAppointmentQueryService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 50;

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final Set<String> ACTIVE_APPOINTMENT_STATUSES =
            Set.of("BOOKED", "ARRIVED", "IN_CONSULTATION");
    private static final Set<String> WAITING_APPOINTMENT_STATUSES =
            Set.of("BOOKED", "ARRIVED");
    private static final Set<String> TERMINAL_SESSION_STATUSES =
            Set.of("COMPLETED", "CANCELLED");

    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final Clock clock;

    @Autowired
    public CustomerAppointmentQueryService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            PersonalDataEncryptionService personalDataEncryptionService) {
        this(
                userRepository,
                appointmentRepository,
                personalDataEncryptionService,
                Clock.system(COLOMBO_ZONE));
    }

    public CustomerAppointmentQueryService(
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public CustomerAppointmentPageResponse listMyAppointments(
            Long authenticatedUserId,
            String viewParam,
            Integer pageParam,
            Integer sizeParam) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        verifyActiveCustomer(authenticatedUserId);

        String view = normalizeView(viewParam);
        int page = pageParam == null ? DEFAULT_PAGE : pageParam;
        int size = sizeParam == null ? DEFAULT_SIZE : sizeParam;
        if (page < 0) {
            throw new InvalidAppointmentViewException("Page index must be 0 or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidAppointmentViewException(
                    "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        ZonedDateTime nowColombo = ZonedDateTime.now(clock).withZoneSameInstant(COLOMBO_ZONE);
        List<Appointment> allAppointments =
                appointmentRepository.findAllDetailedByPatientUserId(authenticatedUserId);

        long totalAppointmentsCount = allAppointments.size();
        long upcomingCount = allAppointments.stream()
                .filter(appointment -> isUpcoming(appointment, nowColombo))
                .count();
        long completedCount = allAppointments.stream()
                .filter(appointment -> "COMPLETED".equalsIgnoreCase(appointment.getStatus()))
                .count();
        long distinctDoctorsCount = allAppointments.stream()
                .map(appointment -> appointment.getSession().getDoctor().getId())
                .distinct()
                .count();

        List<Appointment> filtered = switch (view) {
            case "upcoming" -> allAppointments.stream()
                    .filter(appointment -> isUpcoming(appointment, nowColombo))
                    .sorted(Comparator
                            .comparing((Appointment a) -> a.getSession().getSessionDate())
                            .thenComparing(a -> a.getSession().getStartTime())
                            .thenComparingInt(Appointment::getAppointmentNumber))
                    .toList();
            case "past" -> allAppointments.stream()
                    .filter(appointment -> !isUpcoming(appointment, nowColombo))
                    .sorted(Comparator
                            .comparing((Appointment a) -> a.getSession().getSessionDate()).reversed()
                            .thenComparing(Comparator.comparing(
                                    (Appointment a) -> a.getSession().getStartTime()).reversed())
                            .thenComparing(Comparator.comparing(Appointment::getBookedAt).reversed()))
                    .toList();
            case "all" -> allAppointments;
            default -> throw new InvalidAppointmentViewException(
                    "View must be upcoming, past, or all");
        };

        long totalItems = filtered.size();
        int totalPages = totalItems == 0 ? 0 : (int) Math.ceil((double) totalItems / size);
        int fromIndex = page * size;
        List<CustomerAppointmentSummaryResponse> pageItems = fromIndex >= filtered.size()
                ? List.of()
                : filtered.subList(fromIndex, Math.min(fromIndex + size, filtered.size()))
                        .stream()
                        .map(this::toSummaryResponse)
                        .toList();

        return new CustomerAppointmentPageResponse(
                pageItems,
                view,
                page,
                size,
                totalItems,
                totalPages,
                page + 1 < totalPages,
                page > 0 && totalPages > 0,
                totalAppointmentsCount,
                upcomingCount,
                completedCount,
                distinctDoctorsCount);
    }

    @Transactional(readOnly = true)
    public CustomerAppointmentDetailResponse getMyAppointmentDetail(
            Long authenticatedUserId,
            Long appointmentId) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        verifyActiveCustomer(authenticatedUserId);

        if (appointmentId == null || appointmentId <= 0) {
            throw new AppointmentNotFoundException();
        }

        Appointment appointment = appointmentRepository
                .findDetailedByIdAndPatientUserId(appointmentId, authenticatedUserId)
                .orElseThrow(AppointmentNotFoundException::new);

        return toDetailResponse(appointment);
    }

    private void verifyActiveCustomer(Long authenticatedUserId) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(AppointmentNotFoundException::new);
        if (!user.isActive() || !CUSTOMER_ROLE.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }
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

    private CustomerAppointmentDetailResponse toDetailResponse(Appointment appointment) {
        Session session = appointment.getSession();
        Doctor doctor = session.getDoctor();
        Specialisation specialisation = doctor.getSpecialisation();
        boolean isPhysical = "PHYSICAL".equalsIgnoreCase(session.getSessionType());
        Room room = isPhysical ? session.getRoom() : null;
        ZonedDateTime estimated = computeEstimatedTime(session, appointment.getAppointmentNumber());
        QueueState queueState = computeQueueState(appointment, session);
        String decryptedReason = appointment.getReasonCiphertext() == null
                || appointment.getReasonCiphertext().isBlank()
                ? ""
                : personalDataEncryptionService.decrypt(appointment.getReasonCiphertext());

        return new CustomerAppointmentDetailResponse(
                appointment.getId(),
                appointment.getBookingReference(),
                session.getId(),
                doctor.getId(),
                doctor.getDisplayName(),
                doctor.getSlmcNumber(),
                specialisation.getName(),
                doctor.getQualifications(),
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
                decryptedReason,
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

    private static String normalizeView(String viewParam) {
        if (viewParam == null || viewParam.isBlank()) {
            return "upcoming";
        }
        String normalized = viewParam.trim().toLowerCase(Locale.ROOT);
        if (!"upcoming".equals(normalized)
                && !"past".equals(normalized)
                && !"all".equals(normalized)) {
            throw new InvalidAppointmentViewException("View must be upcoming, past, or all");
        }
        return normalized;
    }

    private record QueueState(Integer nowServingNumber, Integer patientsAhead) {
    }

    public static final class InvalidAppointmentViewException extends RuntimeException {

        public InvalidAppointmentViewException(String message) {
            super(message);
        }
    }

    public static final class AppointmentNotFoundException extends RuntimeException {

        public AppointmentNotFoundException() {
            super("Appointment was not found");
        }
    }
}
