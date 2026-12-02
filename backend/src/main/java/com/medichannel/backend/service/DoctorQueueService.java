package com.medichannel.backend.service;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.ClinicSession;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.repository.ClinicSessionRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Queue actions for a doctor's own session.
 *
 * <p>Session states: scheduled, in_progress, completed. Appointment states used
 * by the queue: booked, arrived, in_consultation, completed, no_show (DEC-005).
 *
 * <p>Every action locks the session row first, so queue actions on one session
 * run one at a time. The doctor is always taken from the authenticated user.
 * A session the doctor does not own is reported as not found.
 */
@Service
public class DoctorQueueService {

    private static final List<String> WAITING_STATUSES = List.of("booked", "arrived");
    private static final String IN_CONSULTATION = "in_consultation";

    private final DoctorScheduleService schedule;
    private final ClinicSessionRepository sessions;
    private final AppointmentRepository appointments;
    private final ConsultationRepository consultations;
    private final Clock clock;

    public DoctorQueueService(
            DoctorScheduleService schedule,
            ClinicSessionRepository sessions,
            AppointmentRepository appointments,
            ConsultationRepository consultations,
            Clock clinicClock) {
        this.schedule = schedule;
        this.sessions = sessions;
        this.appointments = appointments;
        this.consultations = consultations;
        this.clock = clinicClock;
    }

    /** scheduled -> in_progress. */
    @Transactional
    public DoctorSessionResponse startSession(long userId, long sessionId) {
        ClinicSession session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, "scheduled", "Only a scheduled session can be started");
        session.setStatus("in_progress");
        return DoctorSessionResponse.from(session);
    }

    /**
     * Calls the next waiting patient: the lowest booked or arrived number above
     * the current one. The previous patient must be finished first, so no
     * number is skipped or called twice.
     */
    @Transactional
    public DoctorAppointmentResponse callNext(long userId, long sessionId) {
        ClinicSession session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, "in_progress", "Session is not in progress");
        if (currentPatientInConsultation(session)) {
            throw conflict("Finish the current consultation first");
        }
        Appointment next = appointments
                .findFirstBySessionIdAndStatusInAndAppointmentNumberGreaterThanOrderByAppointmentNumberAsc(
                        sessionId, WAITING_STATUSES, session.getCurrentAppointmentNumber())
                .orElseThrow(() -> conflict("No patient is waiting to be called"));
        next.setStatus(IN_CONSULTATION);
        consultations.save(new Consultation(next.getId(), OffsetDateTime.now(clock)));
        session.setCurrentAppointmentNumber(next.getAppointmentNumber());
        return DoctorAppointmentResponse.from(next);
    }

    /** booked -> arrived, while the session is scheduled or in progress. */
    @Transactional
    public DoctorAppointmentResponse markArrived(long userId, long sessionId, long appointmentId) {
        ClinicSession session = lockOwnedSession(userId, sessionId);
        if (!"scheduled".equals(session.getStatus()) && !"in_progress".equals(session.getStatus())) {
            throw conflict("Session is not open for check-in");
        }
        Appointment appointment = appointmentIn(sessionId, appointmentId);
        if (!"booked".equals(appointment.getStatus())) {
            throw conflict("Only a booked appointment can be marked arrived");
        }
        appointment.setStatus("arrived");
        return DoctorAppointmentResponse.from(appointment);
    }

    /** in_consultation -> completed, for the patient currently called. */
    @Transactional
    public DoctorAppointmentResponse completeCurrent(long userId, long sessionId, long appointmentId) {
        return finishCurrent(userId, sessionId, appointmentId, "completed");
    }

    /** in_consultation -> no_show, for the patient currently called. */
    @Transactional
    public DoctorAppointmentResponse markNoShow(long userId, long sessionId, long appointmentId) {
        return finishCurrent(userId, sessionId, appointmentId, "no_show");
    }

    /**
     * in_progress -> completed. Appointments still booked or arrived stay as
     * they are for the doctor to review; they are not changed automatically.
     */
    @Transactional
    public DoctorSessionResponse endSession(long userId, long sessionId) {
        ClinicSession session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, "in_progress", "Only an in-progress session can be ended");
        if (currentPatientInConsultation(session)) {
            throw conflict("Finish the current consultation first");
        }
        session.setStatus("completed");
        return DoctorSessionResponse.from(session);
    }

    private DoctorAppointmentResponse finishCurrent(
            long userId, long sessionId, long appointmentId, String outcome) {
        ClinicSession session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, "in_progress", "Session is not in progress");
        Appointment appointment = appointmentIn(sessionId, appointmentId);
        if (!IN_CONSULTATION.equals(appointment.getStatus())
                || appointment.getAppointmentNumber() != session.getCurrentAppointmentNumber()) {
            throw conflict("Only the patient currently in consultation can be " + outcome);
        }
        appointment.setStatus(outcome);
        consultations.findByAppointmentId(appointment.getId())
                .ifPresent(consultation -> consultation.end(OffsetDateTime.now(clock)));
        return DoctorAppointmentResponse.from(appointment);
    }

    private boolean currentPatientInConsultation(ClinicSession session) {
        if (session.getCurrentAppointmentNumber() == 0) {
            return false;
        }
        Optional<Appointment> current = appointments.findFirstBySessionIdAndAppointmentNumber(
                session.getId(), session.getCurrentAppointmentNumber());
        return current.map(a -> IN_CONSULTATION.equals(a.getStatus())).orElse(false);
    }

    private ClinicSession lockOwnedSession(long userId, long sessionId) {
        long doctorId = schedule.doctorIdFor(userId);
        return sessions.findByIdAndDoctorIdForUpdate(sessionId, doctorId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Session not found"));
    }

    private Appointment appointmentIn(long sessionId, long appointmentId) {
        return appointments.findByIdAndSessionId(appointmentId, sessionId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Appointment not found"));
    }

    private static void requireSessionStatus(ClinicSession session, String expected, String message) {
        if (!expected.equals(session.getStatus())) {
            throw conflict(message);
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
