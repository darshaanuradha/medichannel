package com.medichannel.backend.service;

import com.medichannel.backend.dto.CancelManagerSessionRequest;
import com.medichannel.backend.dto.CreateManagerSessionRequest;
import com.medichannel.backend.dto.DelayManagerSessionRequest;
import com.medichannel.backend.dto.ManagerSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionAvailabilityUpdatePayload;
import com.medichannel.backend.dto.SessionQueueUpdatePayload;
import com.medichannel.backend.dto.UpdateManagerSessionRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Payment;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.realtime.SessionAvailabilityUpdateEvent;
import com.medichannel.backend.realtime.SessionQueueUpdateEvent;
import com.medichannel.backend.realtime.UserNotificationEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetAddress;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.medichannel.backend.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager service for clinic session listing and schedule operations (MN-02).
 */
@Service
public class ManagerSessionService {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final int MAX_PAGE_SIZE = 100;
    private static final LocalDate UNUSED_DATE_PARAM = LocalDate.of(1970, 1, 1);
    private static final Set<String> VALID_SESSION_STATUSES =
            Set.of("OPEN", "SCHEDULED", "IN_PROGRESS", "COMPLETED", "CANCELLED");
    private static final List<String> ACTIVE_APPOINTMENT_STATUSES =
            List.of("BOOKED", "ARRIVED", "IN_CONSULTATION");

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private final SessionRepository sessionRepository;
    private final DoctorRepository doctorRepository;
    private final SpecialisationRepository specialisationRepository;
    private final RoomRepository roomRepository;
    private final AppointmentRepository appointmentRepository;
    private final AuditLogRepository auditLogRepository;
    private final PatientRepository patientRepository;
    private final NotificationRepository notificationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Autowired(required = false)
    private PaymentRepository paymentRepository;

    @Autowired(required = false)
    private ConsultationRepository consultationRepository;

    @Autowired
    public ManagerSessionService(
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            AppointmentRepository appointmentRepository,
            AuditLogRepository auditLogRepository,
            PatientRepository patientRepository,
            NotificationRepository notificationRepository,
            ApplicationEventPublisher eventPublisher) {
        this(
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                roomRepository,
                appointmentRepository,
                auditLogRepository,
                Clock.systemUTC(),
                patientRepository,
                notificationRepository,
                eventPublisher);
    }

    ManagerSessionService(
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            AppointmentRepository appointmentRepository,
            AuditLogRepository auditLogRepository,
            Clock clock) {
        this(
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                roomRepository,
                appointmentRepository,
                auditLogRepository,
                clock,
                null,
                null,
                null);
    }

    ManagerSessionService(
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            AppointmentRepository appointmentRepository,
            AuditLogRepository auditLogRepository,
            Clock clock,
            PatientRepository patientRepository,
            NotificationRepository notificationRepository,
            ApplicationEventPublisher eventPublisher) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.roomRepository = Objects.requireNonNull(roomRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.clock = Objects.requireNonNull(clock);
        this.patientRepository = patientRepository;
        this.notificationRepository = notificationRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerSessionResponse> list(
            int page,
            int size,
            LocalDate date,
            Long doctorId,
            Long roomId,
            String status) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters");
        }
        String normalizedStatus = normalizeStatusFilter(status);

        Page<Session> results = sessionRepository.findManagerSessions(
                date != null,
                date != null ? date : UNUSED_DATE_PARAM,
                doctorId != null,
                doctorId != null ? doctorId : 0L,
                roomId != null,
                roomId != null ? roomId : 0L,
                normalizedStatus != null,
                normalizedStatus != null ? normalizedStatus : "",
                PageRequest.of(page, size));

        List<Session> sessions = results.getContent();
        if (sessions.isEmpty()) {
            return PageResponse.from(results.map(ignored -> null));
        }

        Set<Long> sessionIds = sessions.stream()
                .map(Session::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> doctorIds = sessions.stream()
                .map(Session::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> roomIds = sessions.stream()
                .map(Session::getRoomId)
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

        Map<Long, String> roomNumbersById = roomIds.isEmpty()
                ? Map.of()
                : roomRepository.findAllById(roomIds).stream()
                        .collect(Collectors.toMap(Room::getId, Room::getRoomNumber));

        Map<Long, Long> bookedCountsBySessionId = sessionIds.isEmpty()
                ? Map.of()
                : appointmentRepository.countActiveBySessionIds(sessionIds).stream()
                        .collect(Collectors.toMap(
                                AppointmentRepository.SessionBookedCountProjection::getSessionId,
                                row -> row.getBookedCount() != null ? row.getBookedCount() : 0L));

        Map<Long, Integer> highestNumberBySessionId = sessionIds.isEmpty()
                ? Map.of()
                : appointmentRepository.findHighestAppointmentNumbersBySessionIds(sessionIds).stream()
                        .collect(Collectors.toMap(
                                AppointmentRepository.SessionHighestNumberProjection::getSessionId,
                                row -> row.getHighestAppointmentNumber() != null ? row.getHighestAppointmentNumber() : 0));

        return PageResponse.from(results.map(session -> {
            Doctor doctor = doctorsById.get(session.getDoctorId());
            String doctorName = doctor != null ? doctor.getDisplayName() : "";
            String specName = doctor != null
                    ? specNamesById.getOrDefault(doctor.getSpecialisationId(), "")
                    : "";
            String roomNumber = session.getRoomId() != null
                    ? roomNumbersById.get(session.getRoomId())
                    : null;
            long bookedCount = bookedCountsBySessionId.getOrDefault(session.getId(), 0L);
            int highestIssued = highestNumberBySessionId.getOrDefault(session.getId(), (int) bookedCount);

            return toResponse(session, doctorName, specName, roomNumber, bookedCount, highestIssued);
        }));
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerSessionResponse create(
            CreateManagerSessionRequest request,
            Long actorUserId,
            String ipAddress) {
        Objects.requireNonNull(request, "Session request must not be null");

        validateTimeRange(request.startTime(), request.endTime());

        LocalDate todayColombo = LocalDate.now(clock.withZone(COLOMBO));
        if (request.sessionDate().isBefore(todayColombo)) {
            throw new InvalidRequestException(
                    "Session date cannot be in the past",
                    Map.of("sessionDate", "Session date cannot be before today"));
        }

        Doctor doctor = doctorRepository.findByIdForUpdate(request.doctorId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile was not found"));
        if (!doctor.isActive()) {
            throw new InvalidRequestException(
                    "Selected doctor profile is inactive",
                    Map.of("doctorId", "Selected doctor must be active"));
        }

        String sessionType = request.sessionType();
        Room room = resolveAndValidateRoom(sessionType, request.roomId());

        if (sessionRepository.existsDoctorOverlap(
                doctor.getId(),
                request.sessionDate(),
                request.startTime(),
                request.endTime())) {
            throw doctorOverlapConflict();
        }

        if (room != null && sessionRepository.existsRoomOverlap(
                room.getId(),
                request.sessionDate(),
                request.startTime(),
                request.endTime())) {
            throw roomOverlapConflict();
        }

        Session session = new Session();
        session.setDoctorId(doctor.getId());
        session.setRoomId(room != null ? room.getId() : null);
        session.setSessionDate(request.sessionDate());
        session.setStartTime(request.startTime());
        session.setEndTime(request.endTime());
        session.setSessionType(sessionType);
        session.setMinutesPerPatient(request.minutesPerPatient());
        session.setMaxPatients(request.maxPatients());
        session.setFee(normalizeFee(request.fee()));
        session.setDelayMinutes(0);
        session.setNextAppointmentNumber(1);
        session.setCurrentAppointmentNumber(0);
        session.setStatus("SCHEDULED");

        Session saved = sessionRepository.saveAndFlush(session);

        recordSessionAudit(actorUserId, "SESSION_CREATED", saved.getId(), ipAddress);

        return enrichSingleSession(saved, doctor, room, 0L);
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerSessionResponse update(
            Long id,
            UpdateManagerSessionRequest request,
            Long actorUserId,
            String ipAddress) {
        Objects.requireNonNull(request, "Session request must not be null");

        Session session = sessionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Session was not found"));
        if ("CANCELLED".equals(session.getStatus()) || "COMPLETED".equals(session.getStatus())) {
            throw new ResourceConflictException(
                    "Completed or cancelled sessions cannot be edited");
        }

        validateTimeRange(request.startTime(), request.endTime());

        Doctor doctor = doctorRepository.findByIdForUpdate(request.doctorId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile was not found"));
        boolean changingDoctor = !Objects.equals(session.getDoctorId(), doctor.getId());
        if (changingDoctor && !doctor.isActive()) {
            throw new InvalidRequestException(
                    "Selected doctor profile is inactive",
                    Map.of("doctorId", "Selected doctor must be active"));
        }

        String sessionType = request.sessionType();
        Room room = resolveAndValidateRoom(sessionType, request.roomId());

        long bookedCount = appointmentRepository.countActiveBySessionIds(List.of(id)).stream()
                .mapToLong(row -> row.getBookedCount() != null ? row.getBookedCount() : 0L)
                .sum();
        Integer highestObj = appointmentRepository.findHighestAppointmentNumberForSession(id);
        int highestIssued = highestObj != null ? highestObj : 0;
        long minimumCapacity = Math.max(
                Math.max(bookedCount, highestIssued),
                session.getCurrentAppointmentNumber() != null ? session.getCurrentAppointmentNumber() : 0);
        if (request.maxPatients() < minimumCapacity) {
            throw new ResourceConflictException(
                    "Maximum patients cannot be less than issued appointment numbers",
                    Map.of("maxPatients",
                            "Maximum patients cannot be below highest issued appointment number (" + minimumCapacity + ")"));
        }

        if (sessionRepository.existsDoctorOverlapExcludingSession(
                doctor.getId(),
                request.sessionDate(),
                request.startTime(),
                request.endTime(),
                id)) {
            throw doctorOverlapConflict();
        }

        if (room != null && sessionRepository.existsRoomOverlapExcludingSession(
                room.getId(),
                request.sessionDate(),
                request.startTime(),
                request.endTime(),
                id)) {
            throw roomOverlapConflict();
        }

        session.setDoctorId(doctor.getId());
        session.setRoomId(room != null ? room.getId() : null);
        session.setSessionDate(request.sessionDate());
        session.setStartTime(request.startTime());
        session.setEndTime(request.endTime());
        session.setSessionType(sessionType);
        session.setMinutesPerPatient(request.minutesPerPatient());
        session.setMaxPatients(request.maxPatients());
        session.setFee(normalizeFee(request.fee()));

        Session saved = sessionRepository.saveAndFlush(session);

        recordSessionAudit(actorUserId, "SESSION_UPDATED", saved.getId(), ipAddress);

        return enrichSingleSession(saved, doctor, room, bookedCount);
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerSessionResponse delaySession(
            Long id,
            DelayManagerSessionRequest request,
            Long actorUserId,
            String ipAddress) {
        Objects.requireNonNull(request, "Delay request must not be null");

        Session session = sessionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Session was not found"));
        if (!"OPEN".equals(session.getStatus())
                && !"SCHEDULED".equals(session.getStatus())
                && !"IN_PROGRESS".equals(session.getStatus())) {
            throw new ResourceConflictException(
                    "Only open, scheduled, or in-progress sessions can be delayed");
        }

        int delayMinutes = request.delayMinutes();
        session.setDelayMinutes(delayMinutes);

        List<Appointment> activeAppointments = appointmentRepository.findBySessionIdAndStatusInForUpdate(
                id,
                ACTIVE_APPOINTMENT_STATUSES);

        Session saved = sessionRepository.saveAndFlush(session);
        recordSessionAudit(actorUserId, "SESSION_DELAYED", saved.getId(), ipAddress);

        Doctor doctor = doctorRepository.findById(saved.getDoctorId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile was not found"));
        Room room = saved.getRoomId() != null
                ? roomRepository.findById(saved.getRoomId()).orElse(null)
                : null;

        OffsetDateTime eventTimestamp = OffsetDateTime.ofInstant(clock.instant(), COLOMBO);
        publishDelayNotifications(saved, doctor, activeAppointments, delayMinutes, request.delayReason(), eventTimestamp);
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SessionQueueUpdateEvent(new SessionQueueUpdatePayload(
                    saved.getId(),
                    saved.getStatus(),
                    saved.getCurrentAppointmentNumber(),
                    saved.getDelayMinutes(),
                    null,
                    null,
                    null,
                    eventTimestamp)));
        }

        return enrichSingleSession(saved, doctor, room, activeAppointments.size());
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerSessionResponse cancelSession(
            Long id,
            CancelManagerSessionRequest request,
            Long actorUserId,
            String ipAddress) {
        Session session = sessionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Session was not found"));
        if ("CANCELLED".equals(session.getStatus()) || "COMPLETED".equals(session.getStatus())) {
            throw new ResourceConflictException(
                    "Completed or cancelled sessions cannot be cancelled");
        }

        session.setStatus("CANCELLED");

        OffsetDateTime cancelledAt = OffsetDateTime.ofInstant(clock.instant(), COLOMBO);
        List<Appointment> activeAppointments = appointmentRepository.findBySessionIdAndStatusInForUpdate(
                id,
                ACTIVE_APPOINTMENT_STATUSES);
        for (Appointment appointment : activeAppointments) {
            boolean wasInConsultation = "IN_CONSULTATION".equals(appointment.getStatus());
            appointment.setStatus("CANCELLED");
            appointment.setCancelledAt(cancelledAt);
            if ("paid".equalsIgnoreCase(appointment.getPaymentStatus())) {
                appointment.setPaymentStatus("refunded");
                if (paymentRepository != null && appointment.getId() != null) {
                    paymentRepository.findByAppointmentIdForUpdate(appointment.getId())
                            .ifPresent(payment -> {
                                payment.setPaymentStatus("refunded");
                                paymentRepository.save(payment);
                            });
                }
            } else if (paymentRepository != null && appointment.getId() != null) {
                paymentRepository.findByAppointmentIdForUpdate(appointment.getId())
                        .ifPresent(payment -> {
                            if ("pending".equalsIgnoreCase(payment.getPaymentStatus())) {
                                payment.setPaymentStatus("cancelled");
                                paymentRepository.save(payment);
                            }
                        });
            }
            if (wasInConsultation && consultationRepository != null && appointment.getId() != null) {
                consultationRepository.findByAppointmentId(appointment.getId())
                        .ifPresent(consultation -> consultation.end(cancelledAt));
            }
        }
        appointmentRepository.saveAll(activeAppointments);

        Session saved = sessionRepository.saveAndFlush(session);
        recordSessionAudit(actorUserId, "SESSION_CANCELLED", saved.getId(), ipAddress);

        Doctor doctor = doctorRepository.findById(saved.getDoctorId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile was not found"));
        Room room = saved.getRoomId() != null
                ? roomRepository.findById(saved.getRoomId()).orElse(null)
                : null;

        String cancelledReason = request != null ? request.cancelledReason() : null;
        publishCancellationNotifications(saved, doctor, activeAppointments, cancelledReason, cancelledAt);
        if (eventPublisher != null) {
            Integer highestObj = appointmentRepository.findHighestAppointmentNumberForSession(saved.getId());
            int highestNumber = highestObj != null ? highestObj : 0;
            eventPublisher.publishEvent(new SessionQueueUpdateEvent(new SessionQueueUpdatePayload(
                    saved.getId(),
                    saved.getStatus(),
                    saved.getCurrentAppointmentNumber(),
                    saved.getDelayMinutes(),
                    null,
                    null,
                    null,
                    cancelledAt)));
            eventPublisher.publishEvent(new SessionAvailabilityUpdateEvent(new SessionAvailabilityUpdatePayload(
                    saved.getId(),
                    saved.getStatus(),
                    saved.getMaxPatients() != null ? saved.getMaxPatients() : 0,
                    highestNumber,
                    0L,
                    0,
                    cancelledAt)));
        }

        return enrichSingleSession(saved, doctor, room, 0L);
    }

    private void publishDelayNotifications(
            Session session,
            Doctor doctor,
            List<Appointment> activeAppointments,
            int delayMinutes,
            String delayReason,
            OffsetDateTime createdAt) {
        if (patientRepository == null || notificationRepository == null || activeAppointments.isEmpty()) {
            return;
        }
        Map<Long, Long> userIdByPatientId = resolveRecipientUserIds(activeAppointments);
        if (userIdByPatientId.isEmpty()) {
            return;
        }

        List<Notification> notifications = new ArrayList<>();
        String doctorName = doctor.getDisplayName() != null ? doctor.getDisplayName() : "Doctor";
        String reasonSuffix = (delayReason != null && !delayReason.isBlank())
                ? " Reason: " + delayReason + "."
                : "";
        for (Appointment appointment : activeAppointments) {
            Long recipientUserId = userIdByPatientId.get(appointment.getPatientId());
            if (recipientUserId == null || appointment.getAppointmentNumber() == null) {
                continue;
            }
            long offsetMinutes = Math.addExact(
                    delayMinutes,
                    Math.multiplyExact(
                            (long) appointment.getAppointmentNumber() - 1L,
                            session.getMinutesPerPatient().longValue()));
            LocalTime updatedEstimatedTime = session.getStartTime().plusMinutes(offsetMinutes);
            String message = "Session on "
                    + session.getSessionDate()
                    + " with "
                    + doctorName
                    + " is delayed by "
                    + delayMinutes
                    + " minutes."
                    + reasonSuffix
                    + " Updated estimated time for appointment #"
                    + appointment.getAppointmentNumber()
                    + ": "
                    + updatedEstimatedTime.format(TIME_FORMATTER)
                    + ".";
            notifications.add(new Notification(
                    recipientUserId,
                    "SESSION_DELAYED",
                    message,
                    false,
                    createdAt));
        }
        saveAndPublishNotifications(notifications);
    }

    private void publishCancellationNotifications(
            Session session,
            Doctor doctor,
            List<Appointment> activeAppointments,
            String cancelledReason,
            OffsetDateTime createdAt) {
        if (patientRepository == null || notificationRepository == null || activeAppointments.isEmpty()) {
            return;
        }
        Map<Long, Long> userIdByPatientId = resolveRecipientUserIds(activeAppointments);
        if (userIdByPatientId.isEmpty()) {
            return;
        }

        List<Notification> notifications = new ArrayList<>();
        String doctorName = doctor.getDisplayName() != null ? doctor.getDisplayName() : "Doctor";
        String reasonSuffix = (cancelledReason != null && !cancelledReason.isBlank())
                ? " Reason: " + cancelledReason + "."
                : "";
        for (Appointment appointment : activeAppointments) {
            Long recipientUserId = userIdByPatientId.get(appointment.getPatientId());
            if (recipientUserId == null) {
                continue;
            }
            String numberText = appointment.getAppointmentNumber() != null
                    ? " (appointment #" + appointment.getAppointmentNumber() + ")"
                    : "";
            String message = "Session on "
                    + session.getSessionDate()
                    + " with "
                    + doctorName
                    + " has been cancelled"
                    + numberText
                    + "."
                    + reasonSuffix;
            notifications.add(new Notification(
                    recipientUserId,
                    "SESSION_CANCELLED",
                    message,
                    false,
                    createdAt));
        }
        saveAndPublishNotifications(notifications);
    }

    private Map<Long, Long> resolveRecipientUserIds(List<Appointment> activeAppointments) {
        Set<Long> patientIds = activeAppointments.stream()
                .map(Appointment::getPatientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (patientIds.isEmpty()) {
            return Map.of();
        }
        return patientRepository.findAllById(patientIds).stream()
                .filter(patient -> patient.getId() != null && patient.getUserId() != null)
                .collect(Collectors.toMap(Patient::getId, Patient::getUserId, (left, right) -> left));
    }

    private void saveAndPublishNotifications(List<Notification> notifications) {
        if (notifications.isEmpty()) {
            return;
        }
        List<Notification> saved = notificationRepository.saveAll(notifications);
        notificationRepository.flush();
        if (eventPublisher == null) {
            return;
        }
        for (Notification notification : saved) {
            if (notification.getUserId() != null) {
                eventPublisher.publishEvent(new UserNotificationEvent(
                        notification.getUserId(),
                        NotificationService.toResponse(notification)));
            }
        }
    }

    private ManagerSessionResponse enrichSingleSession(
            Session session,
            Doctor doctor,
            Room room,
            long bookedCount) {
        String specName = specialisationRepository.findById(doctor.getSpecialisationId())
                .map(Specialisation::getName)
                .orElse("");
        Integer highestObj = session.getId() != null
                ? appointmentRepository.findHighestAppointmentNumberForSession(session.getId())
                : null;
        int highestIssued = highestObj != null ? highestObj : (int) bookedCount;
        return toResponse(
                session,
                doctor.getDisplayName(),
                specName,
                room != null ? room.getRoomNumber() : null,
                bookedCount,
                highestIssued);
    }

    private static void validateTimeRange(
            java.time.LocalTime startTime,
            java.time.LocalTime endTime) {
        if (!endTime.isAfter(startTime)) {
            throw new InvalidRequestException(
                    "End time must be after start time",
                    Map.of("endTime", "End time must be after start time"));
        }
    }

    private static ResourceConflictException doctorOverlapConflict() {
        return new ResourceConflictException(
                "Doctor already has an overlapping session at this date and time",
                Map.of("doctorId", "Doctor has an overlapping session in this time slot"));
    }

    private static ResourceConflictException roomOverlapConflict() {
        return new ResourceConflictException(
                "Room is already booked for an overlapping session at this date and time",
                Map.of("roomId", "Room is already in use during this time slot"));
    }

    private Room resolveAndValidateRoom(String sessionType, Long roomId) {
        if ("PHYSICAL".equals(sessionType)) {
            if (roomId == null) {
                throw new InvalidRequestException(
                        "Physical sessions require a room",
                        Map.of("roomId", "Room is required for physical sessions"));
            }
            return loadActiveRoomForUpdate(roomId);
        }
        if ("ONLINE".equals(sessionType)) {
            return roomId == null ? null : loadActiveRoomForUpdate(roomId);
        }
        throw new InvalidRequestException(
                "Session type must be PHYSICAL or ONLINE",
                Map.of("sessionType", "Session type must be PHYSICAL or ONLINE"));
    }

    private Room loadActiveRoomForUpdate(Long roomId) {
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Room was not found"));
        if (!room.isActive()) {
            throw new InvalidRequestException(
                    "Selected room is inactive",
                    Map.of("roomId", "Selected room must be active"));
        }
        return room;
    }

    private void recordSessionAudit(
            Long actorUserId,
            String action,
            Long sessionId,
            String ipAddress) {
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(actorUserId);
        auditLog.setAction(action);
        auditLog.setEntityType("SESSION");
        auditLog.setEntityId(sessionId);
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

    private static BigDecimal normalizeFee(BigDecimal fee) {
        if (fee == null || fee.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidRequestException(
                    "Session fee must be at least 0.00",
                    Map.of("fee", "Session fee must be at least 0.00"));
        }
        return fee.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!VALID_SESSION_STATUSES.contains(normalized)) {
            throw new InvalidRequestException(
                    "Invalid session status",
                    Map.of("status", "Invalid session status"));
        }
        return normalized;
    }

    private static ManagerSessionResponse toResponse(
            Session session,
            String doctorName,
            String specialisationName,
            String roomNumber,
            long bookedCount,
            int highestIssued) {
        int remainingSlots = ("CANCELLED".equalsIgnoreCase(session.getStatus())
                || "COMPLETED".equalsIgnoreCase(session.getStatus()))
                ? 0
                : Math.max(0, (session.getMaxPatients() != null ? session.getMaxPatients() : 0)
                        - Math.max(highestIssued, (int) bookedCount));
        return new ManagerSessionResponse(
                session.getId(),
                session.getDoctorId(),
                doctorName,
                specialisationName,
                session.getRoomId(),
                roomNumber,
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getSessionType(),
                session.getMinutesPerPatient(),
                session.getMaxPatients(),
                session.getFee(),
                bookedCount,
                session.getStatus(),
                session.getDelayMinutes(),
                session.getCurrentAppointmentNumber(),
                remainingSlots);
    }
}
