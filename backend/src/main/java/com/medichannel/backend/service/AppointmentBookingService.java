package com.medichannel.backend.service;

import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.ClinicSession;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ClinicSessionRepository;
import com.medichannel.backend.service.BookingException.Reason;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Books appointments into a session under the rules BR-03 to BR-06.
 *
 * <p>The session row is locked for the whole booking transaction, so two
 * bookings for the same session run one after the other. The duplicate check
 * (BR-04) therefore cannot race. The partial unique index from V6/V7 is a
 * database-level backstop for the same rule and only catches a violation of
 * that index; other constraint failures are rethrown unchanged.
 */
@Service
public class AppointmentBookingService {

    // DEC-005: active statuses for BR-04. Must match the V8 partial index.
    static final List<String> ACTIVE_STATUSES = List.of("booked", "arrived", "in_consultation");
    private static final Duration PHYSICAL_CUTOFF = Duration.ofHours(1);
    private static final Duration ONLINE_CUTOFF = Duration.ofMinutes(30);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ACTIVE_BOOKING_INDEX = "appointments_one_active_per_patient_session";

    private final ClinicSessionRepository sessions;
    private final AppointmentRepository appointments;
    private final Clock clock;

    public AppointmentBookingService(
            ClinicSessionRepository sessions,
            AppointmentRepository appointments,
            Clock clinicClock) {
        this.sessions = sessions;
        this.appointments = appointments;
        this.clock = clinicClock;
    }

    @Transactional
    public Appointment book(long patientId, long sessionId) {
        ClinicSession session = sessions.findByIdForBooking(sessionId)
                .orElseThrow(() -> new BookingException(Reason.SESSION_NOT_FOUND));

        if (!"scheduled".equals(session.getStatus())) {
            throw new BookingException(Reason.SESSION_NOT_OPEN);
        }

        ZonedDateTime now = ZonedDateTime.now(clock);
        if (!now.isBefore(bookingCloses(session))) {
            throw new BookingException(Reason.BOOKING_CLOSED);
        }

        if (appointments.existsByPatientIdAndSessionIdAndStatusIn(
                patientId, sessionId, ACTIVE_STATUSES)) {
            throw new BookingException(Reason.ALREADY_BOOKED);
        }

        int number = session.getNextAppointmentNumber();
        if (number > session.getMaxPatients()) {
            throw new BookingException(Reason.SESSION_FULL);
        }

        session.setNextAppointmentNumber(number + 1);
        try {
            return appointments.saveAndFlush(new Appointment(
                    patientId,
                    sessionId,
                    number,
                    newBookingReference(),
                    OffsetDateTime.now(clock)));
        } catch (DataIntegrityViolationException failure) {
            if (isActiveBookingIndexViolation(failure)) {
                throw new BookingException(Reason.ALREADY_BOOKED);
            }
            throw failure;
        }
    }

    /**
     * BR-06: estimated time = start + (number - 1) x minutes per patient + delay.
     */
    public ZonedDateTime estimatedStart(ClinicSession session, int appointmentNumber) {
        return ZonedDateTime.of(
                        session.getSessionDate(),
                        session.getStartTime(),
                        com.medichannel.backend.config.ClinicClockConfiguration.CLINIC_ZONE)
                .plusMinutes((long) (appointmentNumber - 1) * session.getMinutesPerPatient())
                .plusMinutes(session.getDelayMinutes());
    }

    /**
     * BR-05: physical sessions close 1 hour before start, online sessions 30 minutes.
     */
    ZonedDateTime bookingCloses(ClinicSession session) {
        Duration cutoff = switch (session.getSessionType()) {
            case "physical" -> PHYSICAL_CUTOFF;
            case "online" -> ONLINE_CUTOFF;
            default -> throw new BookingException(Reason.UNSUPPORTED_SESSION_TYPE);
        };
        return ZonedDateTime.of(
                        session.getSessionDate(),
                        session.getStartTime(),
                        com.medichannel.backend.config.ClinicClockConfiguration.CLINIC_ZONE)
                .minus(cutoff);
    }

    private static boolean isActiveBookingIndexViolation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && ACTIVE_BOOKING_INDEX.equalsIgnoreCase(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    private static String newBookingReference() {
        byte[] bytes = new byte[6];
        RANDOM.nextBytes(bytes);
        return "BK-" + HexFormat.of().withUpperCase().formatHex(bytes);
    }
}
