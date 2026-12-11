package com.medichannel.backend.service;

import com.medichannel.backend.dto.AppointmentResponse;
import com.medichannel.backend.dto.BookAppointmentRequest;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionAvailabilityUpdatePayload;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Payment;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.AppointmentNotFoundException;
import com.medichannel.backend.exception.BookingConflictException;
import com.medichannel.backend.exception.PatientProfileMissingException;
import com.medichannel.backend.exception.SessionNotFoundException;
import com.medichannel.backend.realtime.SessionAvailabilityUpdateEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SessionRepository.SessionDetailsProjection;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.medichannel.backend.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentService {

        private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
        private static final List<String> ACTIVE_STATUSES = List.of("BOOKED", "ARRIVED", "IN_CONSULTATION");

        private final PatientRepository patientRepository;
        private final SessionRepository sessionRepository;
        private final AppointmentRepository appointmentRepository;
        private final PaymentRepository paymentRepository;
        private final PersonalDataEncryptionService personalDataEncryptionService;
        private final Clock clock;
        private final ApplicationEventPublisher eventPublisher;

        @Autowired(required = false)
        private DoctorRepository doctorRepository;

        @Autowired(required = false)
        private SpecialisationRepository specialisationRepository;

        @Autowired(required = false)
        private RoomRepository roomRepository;

        @Autowired
        public AppointmentService(
                        PatientRepository patientRepository,
                        SessionRepository sessionRepository,
                        AppointmentRepository appointmentRepository,
                        PaymentRepository paymentRepository,
                        PersonalDataEncryptionService personalDataEncryptionService,
                        ApplicationEventPublisher eventPublisher) {
                this(
                                patientRepository,
                                sessionRepository,
                                appointmentRepository,
                                paymentRepository,
                                personalDataEncryptionService,
                                Clock.systemUTC(),
                                eventPublisher);
        }

        AppointmentService(
                        PatientRepository patientRepository,
                        SessionRepository sessionRepository,
                        AppointmentRepository appointmentRepository,
                        PaymentRepository paymentRepository,
                        PersonalDataEncryptionService personalDataEncryptionService,
                        Clock clock) {
                this(
                                patientRepository,
                                sessionRepository,
                                appointmentRepository,
                                paymentRepository,
                                personalDataEncryptionService,
                                clock,
                                null);
        }

        AppointmentService(
                        PatientRepository patientRepository,
                        SessionRepository sessionRepository,
                        AppointmentRepository appointmentRepository,
                        PaymentRepository paymentRepository,
                        PersonalDataEncryptionService personalDataEncryptionService,
                        Clock clock,
                        ApplicationEventPublisher eventPublisher) {
                this.patientRepository = Objects.requireNonNull(patientRepository);
                this.sessionRepository = Objects.requireNonNull(sessionRepository);
                this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
                this.paymentRepository = Objects.requireNonNull(paymentRepository);
                this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
                this.clock = Objects.requireNonNull(clock);
                this.eventPublisher = eventPublisher;
        }

        @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
        @Transactional
        public AppointmentResponse book(Long authenticatedUserId, BookAppointmentRequest request) {
                return bookInternal(authenticatedUserId, request, false);
        }

        @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
        @Transactional
        public AppointmentResponse bookWalkIn(Long patientUserId, BookAppointmentRequest request) {
                return bookInternal(patientUserId, request, true);
        }

        private AppointmentResponse bookInternal(
                        Long authenticatedUserId,
                        BookAppointmentRequest request,
                        boolean walkIn) {
                Patient patient = patientRepository.findByUserId(authenticatedUserId)
                                .orElseThrow(PatientProfileMissingException::new);
                Session session = sessionRepository.findByIdForUpdate(request.sessionId())
                                .orElseThrow(SessionNotFoundException::new);

                validateBookableSession(session, walkIn);
                validateActiveSessionEntities(session);
                LocalDateTime nowInColombo = LocalDateTime.ofInstant(clock.instant(), COLOMBO);
                if (walkIn) {
                        LocalDateTime sessionEnd = LocalDateTime.of(
                                        session.getSessionDate(), session.getEndTime());
                        if (!sessionEnd.isAfter(nowInColombo)) {
                                throw new BookingConflictException("Session has already ended");
                        }
                } else {
                        LocalDateTime sessionStart = LocalDateTime.of(
                                        session.getSessionDate(), session.getStartTime());
                        long cutoffMinutes = "PHYSICAL".equals(session.getSessionType()) ? 60 : 30;
                        if (!sessionStart.isAfter(nowInColombo.plusMinutes(cutoffMinutes))) {
                                throw new BookingConflictException("The booking cutoff has passed");
                        }
                }

                if (appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                                patient.getId(), session.getId(), ACTIVE_STATUSES)) {
                        throw new BookingConflictException(
                                        "An active appointment already exists for this session");
                }

                int highestNumber = appointmentRepository.findHighestAppointmentNumberForSession(session.getId());
                int nextNumber = Math.addExact(highestNumber, 1);
                if (nextNumber > session.getMaxPatients()) {
                        throw new BookingConflictException("Session capacity has been reached");
                }

                SessionDetailsProjection details = sessionRepository.findDetailsById(session.getId())
                                .orElseThrow(SessionNotFoundException::new);
                OffsetDateTime bookedAt = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

                String trimmedReason = Objects.requireNonNull(request.reason(), "Reason is required").trim();
                Appointment appointment = new Appointment();
                appointment.setPatientId(patient.getId());
                appointment.setSessionId(session.getId());
                appointment.setAppointmentNumber(nextNumber);
                appointment.setBookingReference(UUID.randomUUID().toString());
                appointment.setReasonCiphertext(personalDataEncryptionService.encrypt(trimmedReason));
                appointment.setStatus("BOOKED");
                appointment.setPaymentStatus("pending");
                appointment.setBookedAt(bookedAt);

                try {
                        appointmentRepository.saveAndFlush(appointment);
                        session.setNextAppointmentNumber(Math.addExact(nextNumber, 1));
                        sessionRepository.saveAndFlush(session);
                } catch (DataIntegrityViolationException exception) {
                        if (isUniqueViolation(exception)) {
                                throw new BookingConflictException(
                                                "The booking conflicts with an existing appointment");
                        }
                        throw exception;
                }

                publishSessionAvailabilityUpdate(session, nextNumber, bookedAt);

                Integer nowServing = resolveNowServing(
                                details.getSessionStatus(),
                                session.getCurrentAppointmentNumber());
                Integer patientsAhead = "IN_PROGRESS".equals(details.getSessionStatus())
                                ? Math.toIntExact(appointmentRepository.countActiveAheadInSession(
                                                session.getId(), nextNumber))
                                : null;

                return toResponse(
                                appointment.getId(),
                                appointment.getSessionId(),
                                appointment.getBookingReference(),
                                appointment.getAppointmentNumber(),
                                appointment.getStatus(),
                                appointment.getPaymentStatus(),
                                appointment.getBookedAt(),
                                details,
                                trimmedReason,
                                nowServing,
                                patientsAhead);
        }

        @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
        @Transactional
        public void cancel(Long authenticatedUserId, Long appointmentId) {
                Patient patient = patientRepository.findByUserId(authenticatedUserId)
                                .orElseThrow(PatientProfileMissingException::new);
                Appointment appointment = appointmentRepository
                                .findByIdAndPatientIdForUpdate(appointmentId, patient.getId())
                                .orElseThrow(AppointmentNotFoundException::new);

                if (!"pending".equals(appointment.getPaymentStatus())) {
                        throw new BookingConflictException(
                                        "Only an unpaid appointment can be cancelled");
                }
                if (!"BOOKED".equals(appointment.getStatus())
                                && !"ARRIVED".equals(appointment.getStatus())) {
                        throw new BookingConflictException(
                                        "Appointment is not in a cancellable state");
                }

                Session session = sessionRepository.findByIdForUpdate(appointment.getSessionId())
                                .or(() -> sessionRepository.findById(appointment.getSessionId()))
                                .orElseThrow(SessionNotFoundException::new);
                LocalDateTime nowInColombo = LocalDateTime.ofInstant(clock.instant(), COLOMBO);
                LocalDateTime sessionStart = LocalDateTime.of(
                                session.getSessionDate(), session.getStartTime());
                if (sessionStart.isBefore(nowInColombo.plusHours(3))) {
                        throw new BookingConflictException(
                                        "Appointments can only be cancelled at least three hours before the session");
                }

                OffsetDateTime cancelledAt = OffsetDateTime.ofInstant(clock.instant(), COLOMBO);
                Payment payment = paymentRepository.findByAppointmentIdForUpdate(appointmentId)
                                .orElse(null);
                if (payment != null) {
                        if (!"pending".equals(payment.getPaymentStatus())) {
                                throw new BookingConflictException(
                                                "Payment transaction status conflicts with the pending appointment status");
                        }
                        payment.setPaymentStatus("cancelled");
                        paymentRepository.saveAndFlush(payment);
                }

                appointment.setStatus("CANCELLED");
                appointment.setCancelledAt(cancelledAt);
                appointmentRepository.saveAndFlush(appointment);

                Integer highestObj = appointmentRepository.findHighestAppointmentNumberForSession(session.getId());
                int highestNumber = highestObj != null ? highestObj : 0;
                publishSessionAvailabilityUpdate(session, highestNumber, cancelledAt);
        }

        private void validateActiveSessionEntities(Session session) {
                if (doctorRepository != null && session.getDoctorId() != null) {
                        Doctor doctor = doctorRepository.findById(session.getDoctorId())
                                        .orElseThrow(SessionNotFoundException::new);
                        if (!doctor.isActive()) {
                                throw new BookingConflictException("This doctor is currently inactive");
                        }
                        if (specialisationRepository != null && doctor.getSpecialisationId() != null) {
                                Specialisation spec = specialisationRepository.findById(doctor.getSpecialisationId())
                                                .orElseThrow(SessionNotFoundException::new);
                                if (!spec.isActive()) {
                                        throw new BookingConflictException("This specialisation is currently inactive");
                                }
                        }
                }
                if (roomRepository != null
                                && "PHYSICAL".equalsIgnoreCase(session.getSessionType())
                                && session.getRoomId() != null) {
                        Room room = roomRepository.findById(session.getRoomId())
                                        .orElseThrow(SessionNotFoundException::new);
                        if (!room.isActive()) {
                                throw new BookingConflictException("This consultation room is currently inactive");
                        }
                }
        }

        private void publishSessionAvailabilityUpdate(
                        Session session,
                        int highestNumber,
                        OffsetDateTime updatedAt) {
                if (eventPublisher == null || session.getId() == null) {
                        return;
                }
                long bookedCount = appointmentRepository.countActiveBySessionIds(List.of(session.getId())).stream()
                                .mapToLong(row -> row.getBookedCount() != null ? row.getBookedCount() : 0L)
                                .sum();
                int maxPatients = session.getMaxPatients() != null ? session.getMaxPatients() : 0;
                int remainingSlots = "CANCELLED".equals(session.getStatus())
                                ? 0
                                : Math.max(maxPatients - highestNumber, 0);
                eventPublisher.publishEvent(new SessionAvailabilityUpdateEvent(
                                new SessionAvailabilityUpdatePayload(
                                                session.getId(),
                                                session.getStatus(),
                                                maxPatients,
                                                highestNumber,
                                                bookedCount,
                                                remainingSlots,
                                                updatedAt)));
        }

        @Transactional(readOnly = true)
        public PageResponse<AppointmentResponse> findMyAppointments(
                        Long authenticatedUserId, int page, int size) {
                Patient patient = patientRepository.findByUserId(authenticatedUserId)
                                .orElseThrow(PatientProfileMissingException::new);
                Page<AppointmentRepository.AppointmentHistoryProjection> appointments = appointmentRepository
                                .findByPatientIdOrderByBookedAtDescIdDesc(
                                                patient.getId(), PageRequest.of(page, size));
                return PageResponse.from(appointments.map(this::toResponse));
        }

        private static void validateBookableSession(Session session, boolean walkIn) {
                boolean validStatus = walkIn
                                ? ("OPEN".equals(session.getStatus())
                                                || "SCHEDULED".equals(session.getStatus())
                                                || "IN_PROGRESS".equals(session.getStatus()))
                                : ("OPEN".equals(session.getStatus())
                                                || "SCHEDULED".equals(session.getStatus()));
                if (!validStatus) {
                        throw new BookingConflictException("Session is not open for booking");
                }
                if (!"PHYSICAL".equals(session.getSessionType())
                                && !"ONLINE".equals(session.getSessionType())) {
                        throw new BookingConflictException("Session type is not supported");
                }
                if ("PHYSICAL".equals(session.getSessionType()) && session.getRoomId() == null) {
                        throw new BookingConflictException("A physical session requires a room");
                }
        }

        private AppointmentResponse toResponse(
                        AppointmentRepository.AppointmentHistoryProjection appointment) {
                String decryptedReason = decryptOptional(appointment.getReasonCiphertext());
                Integer nowServing = resolveNowServing(
                                appointment.getSessionStatus(),
                                appointment.getCurrentAppointmentNumber());
                boolean awaitingTurn = "IN_PROGRESS".equals(appointment.getSessionStatus())
                                && ("BOOKED".equals(appointment.getAppointmentStatus())
                                                || "ARRIVED".equals(appointment.getAppointmentStatus()));
                Integer patientsAhead = awaitingTurn ? appointment.getPatientsAhead() : null;
                return toResponse(
                                appointment.getAppointmentId(),
                                appointment.getSessionId(),
                                appointment.getBookingReference(),
                                appointment.getAppointmentNumber(),
                                appointment.getAppointmentStatus(),
                                appointment.getPaymentStatus(),
                                appointment.getBookedAt() == null
                                                ? null
                                                : appointment.getBookedAt().atOffset(ZoneOffset.UTC),
                                appointment,
                                decryptedReason,
                                nowServing,
                                patientsAhead);
        }

        private String decryptOptional(String ciphertext) {
                if (ciphertext == null || ciphertext.isBlank()) {
                        return null;
                }
                return personalDataEncryptionService.decrypt(ciphertext);
        }

        private static Integer resolveNowServing(String sessionStatus, Integer currentAppointmentNumber) {
                if (!"IN_PROGRESS".equals(sessionStatus)
                                || currentAppointmentNumber == null
                                || currentAppointmentNumber <= 0) {
                        return null;
                }
                return currentAppointmentNumber;
        }

        private static AppointmentResponse toResponse(
                        Long appointmentId,
                        Long sessionId,
                        String bookingReference,
                        Integer appointmentNumber,
                        String appointmentStatus,
                        String paymentStatus,
                        OffsetDateTime bookedAt,
                        SessionDetailsProjection session,
                        String reason,
                        Integer nowServing,
                        Integer patientsAhead) {
                long estimateMinutes = Math.addExact(
                                Math.multiplyExact(
                                                (long) appointmentNumber - 1L,
                                                session.getMinutesPerPatient()),
                                session.getDelayMinutes());
                OffsetDateTime estimatedTime = LocalDateTime.of(
                                session.getSessionDate(), session.getStartTime())
                                .plusMinutes(estimateMinutes)
                                .atZone(COLOMBO)
                                .toOffsetDateTime();

                return new AppointmentResponse(
                                appointmentId,
                                sessionId,
                                bookingReference,
                                appointmentNumber,
                                appointmentStatus,
                                paymentStatus,
                                bookedAt,
                                estimatedTime,
                                session.getSessionDate(),
                                session.getStartTime(),
                                session.getEndTime(),
                                session.getSessionType(),
                                session.getSessionStatus(),
                                session.getFee(),
                                session.getDoctorId(),
                                session.getDoctorName(),
                                session.getSpecialisationName(),
                                session.getRoomId(),
                                session.getRoomNumber(),
                                session.getRoomLocation(),
                                reason,
                                nowServing,
                                patientsAhead);
        }

        private static boolean isUniqueViolation(Throwable exception) {
                for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                        if (cause instanceof ConstraintViolationException violation
                                        && "23505".equals(violation.getSQLException().getSQLState())) {
                                return true;
                        }
                        if (cause instanceof SQLException sqlException
                                        && "23505".equals(sqlException.getSQLState())) {
                                return true;
                        }
                }
                return false;
        }
}
