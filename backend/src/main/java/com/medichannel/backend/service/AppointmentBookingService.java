package com.medichannel.backend.service;

import com.medichannel.backend.dto.AppointmentBookingRequest;
import com.medichannel.backend.dto.AppointmentBookingResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.event.SessionAvailabilityChangedEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.UserRepository;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentBookingService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final Set<String> ACTIVE_APPOINTMENT_STATUSES =
            Set.of("BOOKED", "ARRIVED", "IN_CONSULTATION");

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final String BOOKED_STATUS = "BOOKED";
    private static final String PENDING_PAYMENT_STATUS = "PENDING";
    private static final Set<String> BOOKABLE_SESSION_STATUSES = Set.of("SCHEDULED", "OPEN");
    private static final int PHYSICAL_CUTOFF_MINUTES = 60;
    private static final int ONLINE_CUTOFF_MINUTES = 30;
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";
    private static final DateTimeFormatter REF_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd");

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final SessionRepository sessionRepository;
    private final AppointmentRepository appointmentRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public AppointmentBookingService(
            UserRepository userRepository,
            PatientRepository patientRepository,
            SessionRepository sessionRepository,
            AppointmentRepository appointmentRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            ApplicationEventPublisher eventPublisher) {
        this(
                userRepository,
                patientRepository,
                sessionRepository,
                appointmentRepository,
                personalDataEncryptionService,
                eventPublisher,
                Clock.system(COLOMBO_ZONE));
    }

    public AppointmentBookingService(
            UserRepository userRepository,
            PatientRepository patientRepository,
            SessionRepository sessionRepository,
            AppointmentRepository appointmentRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.eventPublisher = Objects.requireNonNull(eventPublisher);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public AppointmentBookingResponse bookAppointment(
            Long authenticatedUserId,
            AppointmentBookingRequest request) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        Objects.requireNonNull(request, "Booking request must not be null");

        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(PatientProfileNotFoundException::new);
        if (!user.isActive() || !CUSTOMER_ROLE.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }

        Patient patient = patientRepository.findByUserId(authenticatedUserId)
                .orElseThrow(PatientProfileNotFoundException::new);

        Session session = sessionRepository.findByIdForUpdate(request.sessionId())
                .orElseThrow(SessionNotFoundException::new);

        ZonedDateTime nowColombo = ZonedDateTime.now(clock).withZoneSameInstant(COLOMBO_ZONE);
        validateSessionForBooking(session, nowColombo);

        if (appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                patient.getId(), session.getId(), ACTIVE_APPOINTMENT_STATUSES)) {
            throw new DuplicateActiveBookingException();
        }

        int allocatedNumber = session.getNextAppointmentNumber();
        if (allocatedNumber < 1 || allocatedNumber > session.getMaxPatients()) {
            throw new SessionFullException();
        }

        session.setNextAppointmentNumber(allocatedNumber + 1);
        sessionRepository.saveAndFlush(session);

        String trimmedReason = request.reason().trim();
        String encryptedReason = personalDataEncryptionService.encrypt(trimmedReason);
        String bookingReference = generateBookingReference(session, allocatedNumber);
        OffsetDateTime bookedAt = nowColombo.toOffsetDateTime();

        Appointment appointment = new Appointment();
        appointment.setPatient(patient);
        appointment.setSession(session);
        appointment.setAppointmentNumber(allocatedNumber);
        appointment.setBookingReference(bookingReference);
        appointment.setReasonCiphertext(encryptedReason);
        appointment.setStatus(BOOKED_STATUS);
        appointment.setPaymentStatus(PENDING_PAYMENT_STATUS);
        appointment.setBookedAt(bookedAt);

        Appointment saved;
        try {
            saved = appointmentRepository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException exception) {
            if (isUniqueConstraintViolation(exception)) {
                throw new DuplicateActiveBookingException();
            }
            throw new BookingFailedException();
        }

        int numbersRemaining = Math.max(
                0, session.getMaxPatients() - (session.getNextAppointmentNumber() - 1));
        eventPublisher.publishEvent(new SessionAvailabilityChangedEvent(
                session.getId(), numbersRemaining, session.getMaxPatients()));

        ZonedDateTime sessionStartColombo = ZonedDateTime.of(
                session.getSessionDate(), session.getStartTime(), COLOMBO_ZONE);
        long offsetMinutes = (long) (allocatedNumber - 1) * session.getMinutesPerPatient()
                + session.getDelayMinutes();
        ZonedDateTime estimatedColombo = sessionStartColombo.plusMinutes(offsetMinutes);

        Doctor doctor = session.getDoctor();
        Specialisation specialisation = doctor.getSpecialisation();
        boolean isPhysical = "PHYSICAL".equalsIgnoreCase(session.getSessionType());
        Room room = isPhysical ? session.getRoom() : null;

        return new AppointmentBookingResponse(
                saved.getId(),
                saved.getBookingReference(),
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
                saved.getAppointmentNumber(),
                estimatedColombo.toLocalTime(),
                estimatedColombo.toOffsetDateTime(),
                session.getFee(),
                saved.getStatus(),
                saved.getPaymentStatus(),
                saved.getBookedAt());
    }

    private static void validateSessionForBooking(Session session, ZonedDateTime nowColombo) {
        Doctor doctor = session.getDoctor();
        if (doctor == null || !doctor.isActive()) {
            throw new BookingNotAllowedException("This doctor is not currently available for booking");
        }
        Specialisation specialisation = doctor.getSpecialisation();
        if (specialisation == null || !specialisation.isActive()) {
            throw new BookingNotAllowedException("This session is not available for booking");
        }
        String status = session.getStatus();
        if (status == null || !BOOKABLE_SESSION_STATUSES.contains(status.toUpperCase(Locale.ROOT))) {
            throw new BookingNotAllowedException("This session is closed for booking");
        }
        if (session.getMaxPatients() < 1 || session.getMaxPatients() > 60) {
            throw new BookingNotAllowedException("Session capacity is invalid");
        }
        if (session.getMinutesPerPatient() < 5 || session.getMinutesPerPatient() > 30) {
            throw new BookingNotAllowedException("Session slot duration is invalid");
        }

        String sessionType = session.getSessionType() == null
                ? ""
                : session.getSessionType().toUpperCase(Locale.ROOT);
        if ("PHYSICAL".equals(sessionType)) {
            if (session.getRoom() == null || !session.getRoom().isActive()) {
                throw new BookingNotAllowedException("Physical session room is not available");
            }
        } else if ("ONLINE".equals(sessionType)) {
            if (session.getRoom() != null) {
                throw new BookingNotAllowedException("Online session configuration is invalid");
            }
        } else {
            throw new BookingNotAllowedException("Session type is invalid");
        }

        ZonedDateTime sessionStart = ZonedDateTime.of(
                session.getSessionDate(), session.getStartTime(), COLOMBO_ZONE);
        int cutoffMinutes = "PHYSICAL".equals(sessionType)
                ? PHYSICAL_CUTOFF_MINUTES
                : ONLINE_CUTOFF_MINUTES;
        ZonedDateTime cutoff = sessionStart.minusMinutes(cutoffMinutes);
        if (!nowColombo.isBefore(cutoff)) {
            throw new BookingClosedException();
        }
    }

    private String generateBookingReference(Session session, int appointmentNumber) {
        byte[] randomBytes = new byte[3];
        secureRandom.nextBytes(randomBytes);
        String suffix = HexFormat.of().withUpperCase().formatHex(randomBytes);
        String datePart = session.getSessionDate().format(REF_DATE_FORMAT);
        return "MC-" + datePart + "-" + session.getId() + "-"
                + String.format(Locale.ROOT, "%02d", appointmentNumber) + "-" + suffix;
    }

    private static boolean isUniqueConstraintViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    public static final class PatientProfileNotFoundException extends RuntimeException {

        public PatientProfileNotFoundException() {
            super("Customer profile was not found");
        }
    }

    public static final class SessionNotFoundException extends RuntimeException {

        public SessionNotFoundException() {
            super("Session was not found");
        }
    }

    public static final class BookingNotAllowedException extends RuntimeException {

        public BookingNotAllowedException(String message) {
            super(message);
        }
    }

    public static final class BookingClosedException extends RuntimeException {

        public BookingClosedException() {
            super("Booking window for this session has closed");
        }
    }

    public static final class SessionFullException extends RuntimeException {

        public SessionFullException() {
            super("This session is full");
        }
    }

    public static final class DuplicateActiveBookingException extends RuntimeException {

        public DuplicateActiveBookingException() {
            super("You already have an active appointment for this session");
        }
    }

    public static final class BookingFailedException extends RuntimeException {

        public BookingFailedException() {
            super("Unable to complete appointment booking");
        }
    }
}
