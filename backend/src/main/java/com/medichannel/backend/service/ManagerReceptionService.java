package com.medichannel.backend.service;

import com.medichannel.backend.dto.AppointmentResponse;
import com.medichannel.backend.dto.BookAppointmentRequest;
import com.medichannel.backend.dto.CreateWalkInAppointmentRequest;
import com.medichannel.backend.dto.ManagerPatientSearchResponse;
import com.medichannel.backend.dto.ManagerReceptionAppointmentResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.RecordManagerPaymentRequest;
import com.medichannel.backend.dto.SessionQueueUpdatePayload;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Payment;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.realtime.SessionQueueUpdateEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetAddress;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager service for reception queue listing and front-desk operations (MN-03).
 */
@Service
public class ManagerReceptionService {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final int MAX_PAGE_SIZE = 100;
    private static final LocalDate UNUSED_DATE_PARAM = LocalDate.of(1970, 1, 1);
    private static final Set<String> VALID_APPOINTMENT_STATUSES =
            Set.of("BOOKED", "ARRIVED", "IN_CONSULTATION", "COMPLETED", "NO_SHOW", "CANCELLED");

    private final AppointmentRepository appointmentRepository;
    private final SessionRepository sessionRepository;
    private final DoctorRepository doctorRepository;
    private final SpecialisationRepository specialisationRepository;
    private final RoomRepository roomRepository;
    private final PatientRepository patientRepository;
    private final PaymentRepository paymentRepository;
    private final AuditLogRepository auditLogRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final AppointmentService appointmentService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    private Environment environment;

    @Autowired(required = false)
    private NicHmacService nicHmacService;

    @Autowired(required = false)
    private EmailHmacService emailHmacService;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired
    public ManagerReceptionService(
            AppointmentRepository appointmentRepository,
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            PatientRepository patientRepository,
            PaymentRepository paymentRepository,
            AuditLogRepository auditLogRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            AppointmentService appointmentService,
            ApplicationEventPublisher eventPublisher) {
        this(
                appointmentRepository,
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                roomRepository,
                patientRepository,
                paymentRepository,
                auditLogRepository,
                personalDataEncryptionService,
                appointmentService,
                Clock.systemUTC(),
                eventPublisher);
    }

    ManagerReceptionService(
            AppointmentRepository appointmentRepository,
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            PatientRepository patientRepository,
            PaymentRepository paymentRepository,
            AuditLogRepository auditLogRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            AppointmentService appointmentService,
            Clock clock) {
        this(
                appointmentRepository,
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                roomRepository,
                patientRepository,
                paymentRepository,
                auditLogRepository,
                personalDataEncryptionService,
                appointmentService,
                clock,
                null);
    }

    ManagerReceptionService(
            AppointmentRepository appointmentRepository,
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            PatientRepository patientRepository,
            PaymentRepository paymentRepository,
            AuditLogRepository auditLogRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            AppointmentService appointmentService,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.roomRepository = Objects.requireNonNull(roomRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.appointmentService = Objects.requireNonNull(appointmentService);
        this.clock = Objects.requireNonNull(clock);
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerReceptionAppointmentResponse> list(
            int page,
            int size,
            LocalDate date,
            Long sessionId,
            String status,
            Integer appointmentNumber) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters");
        }
        if (sessionId != null && sessionId <= 0) {
            throw new InvalidRequestException(
                    "Session ID must be positive",
                    Map.of("sessionId", "Session ID must be positive"));
        }
        if (appointmentNumber != null && appointmentNumber <= 0) {
            throw new InvalidRequestException(
                    "Appointment number must be positive",
                    Map.of("appointmentNumber", "Appointment number must be positive"));
        }

        String normalizedStatus = normalizeStatusFilter(status);
        LocalDate effectiveDate = (date == null && sessionId == null)
                ? LocalDate.now(clock.withZone(COLOMBO))
                : date;

        Page<Appointment> results = appointmentRepository.findManagerAppointments(
                effectiveDate != null,
                effectiveDate != null ? effectiveDate : UNUSED_DATE_PARAM,
                sessionId != null,
                sessionId != null ? sessionId : 0L,
                normalizedStatus != null,
                normalizedStatus != null ? normalizedStatus : "",
                appointmentNumber != null,
                appointmentNumber != null ? appointmentNumber : 0,
                PageRequest.of(page, size));

        List<Appointment> appointments = results.getContent();
        if (appointments.isEmpty()) {
            return PageResponse.from(results.map(ignored -> null));
        }

        Set<Long> appointmentIds = appointments.stream()
                .map(Appointment::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> sessionIds = appointments.stream()
                .map(Appointment::getSessionId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> patientIds = appointments.stream()
                .map(Appointment::getPatientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, Session> sessionsById = sessionIds.isEmpty()
                ? Map.of()
                : sessionRepository.findAllById(sessionIds).stream()
                        .collect(Collectors.toMap(Session::getId, Function.identity()));

        Set<Long> doctorIds = sessionsById.values().stream()
                .map(Session::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> roomIds = sessionsById.values().stream()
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

        Map<Long, Patient> patientsById = patientIds.isEmpty()
                ? Map.of()
                : patientRepository.findAllById(patientIds).stream()
                        .collect(Collectors.toMap(Patient::getId, Function.identity()));

        Map<Long, Payment> paymentsByAppointmentId = appointmentIds.isEmpty()
                ? Map.of()
                : paymentRepository.findByAppointmentIdIn(appointmentIds).stream()
                        .collect(Collectors.toMap(Payment::getAppointmentId, Function.identity()));

        return PageResponse.from(results.map(appointment -> {
            Session session = sessionsById.get(appointment.getSessionId());
            Doctor doctor = session != null ? doctorsById.get(session.getDoctorId()) : null;
            Patient patient = patientsById.get(appointment.getPatientId());
            Payment payment = paymentsByAppointmentId.get(appointment.getId());

            String specName = doctor != null
                    ? specNamesById.getOrDefault(doctor.getSpecialisationId(), "")
                    : "";
            String roomNumber = (session != null && session.getRoomId() != null)
                    ? roomNumbersById.get(session.getRoomId())
                    : null;

            return toResponse(appointment, session, doctor, specName, roomNumber, patient, payment);
        }));
    }

    @Transactional
    public ManagerReceptionAppointmentResponse markArrived(
            Long id,
            Long actorUserId,
            String ipAddress) {
        Appointment appointment = appointmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment was not found"));
        Session session = sessionRepository.findByIdForUpdate(appointment.getSessionId())
                .or(() -> sessionRepository.findById(appointment.getSessionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Session was not found"));

        if ("ONLINE".equalsIgnoreCase(session.getSessionType())) {
            throw new ResourceConflictException(
                    "Online appointments do not require reception arrival check-in");
        }
        if ("CANCELLED".equals(session.getStatus()) || "COMPLETED".equals(session.getStatus())) {
            throw new ResourceConflictException(
                    "Cannot mark patient arrived for a completed or cancelled session");
        }
        if (!"BOOKED".equals(appointment.getStatus())) {
            throw new ResourceConflictException(
                    "Only booked appointments can be marked as arrived");
        }

        appointment.setStatus("ARRIVED");
        Appointment saved = appointmentRepository.saveAndFlush(appointment);
        recordAudit(actorUserId, "APPOINTMENT_ARRIVED", "APPOINTMENT", saved.getId(), ipAddress);

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SessionQueueUpdateEvent(new SessionQueueUpdatePayload(
                    session.getId(),
                    session.getStatus(),
                    session.getCurrentAppointmentNumber(),
                    session.getDelayMinutes(),
                    saved.getId(),
                    saved.getAppointmentNumber(),
                    saved.getStatus(),
                    OffsetDateTime.ofInstant(clock.instant(), COLOMBO))));
        }

        Payment existingPayment = saved.getId() != null
                ? paymentRepository.findByAppointmentId(saved.getId()).orElse(null)
                : null;
        return enrichSingleAppointment(saved, session, existingPayment);
    }

    @Transactional
    public ManagerReceptionAppointmentResponse recordPayment(
            Long id,
            RecordManagerPaymentRequest request,
            Long actorUserId,
            String ipAddress) {
        Objects.requireNonNull(request, "Payment request must not be null");

        Appointment appointment = appointmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment was not found"));
        if ("CANCELLED".equalsIgnoreCase(appointment.getStatus())
                || "NO_SHOW".equalsIgnoreCase(appointment.getStatus())) {
            throw new ResourceConflictException(
                    "Cannot record payment for a cancelled or no-show appointment");
        }
        String targetPaymentStatus = "PENDING".equalsIgnoreCase(request.paymentStatus())
                ? "pending"
                : "paid";
        if ("paid".equalsIgnoreCase(appointment.getPaymentStatus())) {
            throw new ResourceConflictException(
                    "Payment has already been recorded for this appointment");
        }
        Payment existingPayment = null;
        if (paymentRepository.existsByAppointmentId(id)) {
            existingPayment = paymentRepository.findByAppointmentIdForUpdate(id).orElse(null);
            if (existingPayment == null
                    || !"pending".equalsIgnoreCase(existingPayment.getPaymentStatus())) {
                throw new ResourceConflictException(
                        "Payment has already been recorded for this appointment");
            }
        }

        Session session = sessionRepository.findById(appointment.getSessionId())
                .orElseThrow(() -> new ResourceNotFoundException("Session was not found"));

        BigDecimal normalizedAmount = normalizeAmount(request.amount());
        if (session.getFee() != null) {
            BigDecimal expectedFee = session.getFee().setScale(2, RoundingMode.UNNECESSARY);
            if (normalizedAmount.compareTo(expectedFee) != 0) {
                throw new InvalidRequestException(
                        "Payment amount must match the session fee",
                        Map.of("amount", "Payment amount must equal session fee (" + expectedFee.toPlainString() + ")"));
            }
        }

        String paymentMethod = normalizePaymentMethod(request.paymentMethod());
        OffsetDateTime paidAt = "paid".equals(targetPaymentStatus)
                ? OffsetDateTime.ofInstant(clock.instant(), COLOMBO)
                : null;

        Payment payment = existingPayment != null ? existingPayment : new Payment();
        payment.setAppointmentId(appointment.getId());
        payment.setAmount(normalizedAmount);
        payment.setPaymentMethod(paymentMethod);
        payment.setPaymentStatus(targetPaymentStatus);
        payment.setPaidAt(paidAt);
        payment.setRecordedBy(actorUserId);

        Payment savedPayment;
        try {
            savedPayment = paymentRepository.saveAndFlush(payment);
        } catch (DataIntegrityViolationException exception) {
            throw new ResourceConflictException(
                    "Payment has already been recorded for this appointment");
        }

        appointment.setPaymentStatus(targetPaymentStatus);
        Appointment savedAppointment = appointmentRepository.saveAndFlush(appointment);

        recordAudit(actorUserId, "PAYMENT_RECORDED", "PAYMENT", savedPayment.getId(), ipAddress);

        return enrichSingleAppointment(savedAppointment, session, savedPayment);
    }

    @Transactional
    public ManagerReceptionAppointmentResponse createWalkIn(
            CreateWalkInAppointmentRequest request,
            Long actorUserId,
            String ipAddress) {
        Objects.requireNonNull(request, "Walk-in appointment request must not be null");

        String effectiveReason = (request.reason() != null && !request.reason().isBlank())
                ? request.reason()
                : "Walk-in consultation";
        AppointmentResponse booked = appointmentService.bookWalkIn(
                request.patientUserId(),
                new BookAppointmentRequest(request.sessionId(), effectiveReason));

        recordAudit(
                actorUserId,
                "WALK_IN_APPOINTMENT_CREATED",
                "APPOINTMENT",
                booked.appointmentId(),
                ipAddress);

        Appointment appointment = appointmentRepository.findById(booked.appointmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Appointment was not found"));
        Session session = sessionRepository.findById(booked.sessionId())
                .orElseThrow(() -> new ResourceNotFoundException("Session was not found"));

        return enrichSingleAppointment(appointment, session, null);
    }

    @Transactional(readOnly = true)
    public List<ManagerPatientSearchResponse> searchPatients(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return List.of();
        }
        String trimmed = rawQuery.trim();
        if (trimmed.length() > 120) {
            throw new InvalidRequestException("Search query must be at most 120 characters");
        }

        Map<Long, Patient> matches = new LinkedHashMap<>();

        if (trimmed.matches("^[1-9]\\d{0,18}$")) {
            long numericId = Long.parseLong(trimmed);
            patientRepository.findByUserId(numericId).ifPresent(p -> matches.put(p.getId(), p));
            patientRepository.findById(numericId).ifPresent(p -> matches.put(p.getId(), p));
        }

        if (nicHmacService != null) {
            patientRepository.findByNicHmac(nicHmacService.computeNicHmac(trimmed))
                    .ifPresent(p -> matches.put(p.getId(), p));
        }

        if (trimmed.contains("@") && emailHmacService != null && userRepository != null) {
            userRepository.findByEmailHmac(emailHmacService.computeEmailHmac(trimmed))
                    .flatMap(user -> patientRepository.findByUserId(user.getId()))
                    .ifPresent(p -> matches.put(p.getId(), p));
        }

        if (matches.size() < 15) {
            String lowerNeedle = trimmed.toLowerCase(Locale.ROOT);
            for (Patient candidate : patientRepository.findAll()) {
                if (matches.containsKey(candidate.getId())) {
                    continue;
                }
                String fullName = safeDecryptForSearch(candidate.getFullNameCiphertext());
                String phone = safeDecryptForSearch(candidate.getPhoneCiphertext());
                String nic = safeDecryptForSearch(candidate.getNicCiphertext());
                boolean matched = (fullName != null && fullName.toLowerCase(Locale.ROOT).contains(lowerNeedle))
                        || (phone != null && phone.toLowerCase(Locale.ROOT).contains(lowerNeedle))
                        || (nic != null && nic.toLowerCase(Locale.ROOT).contains(lowerNeedle));
                if (matched) {
                    matches.put(candidate.getId(), candidate);
                    if (matches.size() >= 15) {
                        break;
                    }
                }
            }
        }

        List<ManagerPatientSearchResponse> responses = new ArrayList<>(matches.size());
        for (Patient patient : matches.values()) {
            String fullName = safeDecryptForSearch(patient.getFullNameCiphertext());
            String phone = safeDecryptForSearch(patient.getPhoneCiphertext());
            String nic = safeDecryptForSearch(patient.getNicCiphertext());
            responses.add(new ManagerPatientSearchResponse(
                    patient.getUserId(),
                    patient.getId(),
                    fullName != null ? fullName : "Patient #" + patient.getId(),
                    maskPhone(phone),
                    maskNic(nic)));
        }
        return responses;
    }

    private String safeDecryptForSearch(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return null;
        }
        try {
            return decryptOptional(ciphertext);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return null;
        }
    }

    private static String maskNic(String nic) {
        if (nic == null || nic.isBlank()) {
            return null;
        }
        String trimmed = nic.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        return "*".repeat(trimmed.length() - 4) + trimmed.substring(trimmed.length() - 4);
    }

    private ManagerReceptionAppointmentResponse enrichSingleAppointment(
            Appointment appointment,
            Session session,
            Payment payment) {
        Doctor doctor = session != null && session.getDoctorId() != null
                ? doctorRepository.findById(session.getDoctorId()).orElse(null)
                : null;
        String specName = doctor != null && doctor.getSpecialisationId() != null
                ? specialisationRepository.findById(doctor.getSpecialisationId())
                        .map(Specialisation::getName)
                        .orElse("")
                : "";
        String roomNumber = session != null && session.getRoomId() != null
                ? roomRepository.findById(session.getRoomId())
                        .map(Room::getRoomNumber)
                        .orElse(null)
                : null;
        Patient patient = appointment.getPatientId() != null
                ? patientRepository.findById(appointment.getPatientId()).orElse(null)
                : null;

        return toResponse(appointment, session, doctor, specName, roomNumber, patient, payment);
    }

    private ManagerReceptionAppointmentResponse toResponse(
            Appointment appointment,
            Session session,
            Doctor doctor,
            String specName,
            String roomNumber,
            Patient patient,
            Payment payment) {
        String doctorName = doctor != null ? doctor.getDisplayName() : "";
        Long patientUserId = patient != null ? patient.getUserId() : null;
        String patientName = decryptOptional(patient != null ? patient.getFullNameCiphertext() : null);
        String patientPhone = maskPhone(decryptOptional(patient != null ? patient.getPhoneCiphertext() : null));

        BigDecimal amount = payment != null ? payment.getAmount() : null;
        String paymentMethod = payment != null ? payment.getPaymentMethod() : null;
        OffsetDateTime paidAt = payment != null ? payment.getPaidAt() : null;
        OffsetDateTime estimatedTime = computeEstimatedTime(session, appointment);

        return new ManagerReceptionAppointmentResponse(
                appointment.getId(),
                appointment.getAppointmentNumber(),
                appointment.getSessionId(),
                session != null ? session.getSessionDate() : null,
                session != null ? session.getStartTime() : null,
                doctorName,
                specName,
                roomNumber,
                patientUserId,
                patientName,
                patientPhone,
                appointment.getStatus(),
                appointment.getPaymentStatus(),
                amount,
                paymentMethod,
                paidAt,
                estimatedTime);
    }

    private void recordAudit(
            Long actorUserId,
            String action,
            String entityType,
            Long entityId,
            String ipAddress) {
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(actorUserId);
        auditLog.setAction(action);
        auditLog.setEntityType(entityType);
        auditLog.setEntityId(entityId);
        auditLog.setIpAddress(parseIpLiteral(ipAddress));
        auditLogRepository.saveAndFlush(auditLog);
    }

    private static BigDecimal normalizeAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidRequestException(
                    "Payment amount must be at least 0.00",
                    Map.of("amount", "Payment amount must be at least 0.00"));
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new InvalidRequestException(
                    "Payment amount must have at most 2 decimal places",
                    Map.of("amount", "Payment amount must have at most 2 decimal places"));
        }
    }

    private static String normalizePaymentMethod(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.isBlank()) {
            throw new InvalidRequestException(
                    "Payment method is required",
                    Map.of("paymentMethod", "Payment method is required"));
        }
        String normalized = paymentMethod.trim().toUpperCase(Locale.ROOT);
        if (!"CASH".equals(normalized) && !"CARD".equals(normalized)) {
            throw new InvalidRequestException(
                    "Payment method must be CASH or CARD",
                    Map.of("paymentMethod", "Payment method must be CASH or CARD"));
        }
        return normalized;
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

    private static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String trimmed = phone.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        return "*".repeat(trimmed.length() - 4) + trimmed.substring(trimmed.length() - 4);
    }

    private static OffsetDateTime computeEstimatedTime(Session session, Appointment appointment) {
        if (session == null
                || session.getSessionDate() == null
                || session.getStartTime() == null
                || appointment.getAppointmentNumber() == null
                || session.getMinutesPerPatient() == null) {
            return null;
        }
        long delayMinutes = session.getDelayMinutes() != null ? session.getDelayMinutes().longValue() : 0L;
        long offsetMinutes = Math.addExact(
                delayMinutes,
                Math.multiplyExact(
                        (long) appointment.getAppointmentNumber() - 1L,
                        session.getMinutesPerPatient().longValue()));
        return LocalDateTime.of(session.getSessionDate(), session.getStartTime())
                .plusMinutes(offsetMinutes)
                .atZone(COLOMBO)
                .toOffsetDateTime();
    }

    private static String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!VALID_APPOINTMENT_STATUSES.contains(normalized)) {
            throw new InvalidRequestException(
                    "Invalid appointment status",
                    Map.of("status", "Invalid appointment status"));
        }
        return normalized;
    }
}
