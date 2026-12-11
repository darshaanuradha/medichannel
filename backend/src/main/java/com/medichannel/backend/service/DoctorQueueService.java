package com.medichannel.backend.service;

import com.medichannel.backend.config.CacheConfig;
import com.medichannel.backend.dto.DoctorAppointmentResponse;
import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.dto.SessionAvailabilityUpdatePayload;
import com.medichannel.backend.dto.SessionQueueUpdatePayload;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.realtime.SessionAvailabilityUpdateEvent;
import com.medichannel.backend.realtime.SessionQueueUpdateEvent;
import com.medichannel.backend.realtime.UserNotificationEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Queue actions for a doctor's own session (FR-013, RT-01, RT-04).
 *
 * <p>Uses canonical V7 UPPERCASE statuses:
 * Session: OPEN, SCHEDULED, IN_PROGRESS, COMPLETED, CANCELLED.
 * Appointment: BOOKED, ARRIVED, IN_CONSULTATION, COMPLETED, NO_SHOW, CANCELLED.
 */
@Service
public class DoctorQueueService {

    private static final String SESSION_OPEN = "OPEN";
    private static final String SESSION_SCHEDULED = "SCHEDULED";
    private static final String SESSION_IN_PROGRESS = "IN_PROGRESS";
    private static final String SESSION_COMPLETED = "COMPLETED";

    private static final String APPT_BOOKED = "BOOKED";
    private static final String APPT_ARRIVED = "ARRIVED";
    private static final String APPT_IN_CONSULTATION = "IN_CONSULTATION";
    private static final String APPT_COMPLETED = "COMPLETED";
    private static final String APPT_NO_SHOW = "NO_SHOW";

    private static final List<String> WAITING_STATUSES = List.of(APPT_BOOKED, APPT_ARRIVED);

    private final DoctorScheduleService schedule;
    private final SessionRepository sessions;
    private final AppointmentRepository appointments;
    private final ConsultationRepository consultations;
    private final PatientRepository patients;
    private final NotificationRepository notifications;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Autowired
    public DoctorQueueService(
            DoctorScheduleService schedule,
            SessionRepository sessions,
            AppointmentRepository appointments,
            ConsultationRepository consultations,
            PatientRepository patients,
            NotificationRepository notifications,
            ApplicationEventPublisher eventPublisher,
            Clock clinicClock) {
        this.schedule = schedule;
        this.sessions = sessions;
        this.appointments = appointments;
        this.consultations = consultations;
        this.patients = patients;
        this.notifications = notifications;
        this.eventPublisher = eventPublisher;
        this.clock = clinicClock;
    }

    /** OPEN/SCHEDULED -> IN_PROGRESS. */
    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public DoctorSessionResponse startSession(long userId, long sessionId) {
        Session session = lockOwnedSession(userId, sessionId);
        if (!SESSION_SCHEDULED.equals(session.getStatus())
                && !SESSION_OPEN.equals(session.getStatus())) {
            throw conflict("Only a scheduled or open session can be started");
        }
        session.setStatus(SESSION_IN_PROGRESS);
        sessions.saveAndFlush(session);
        publishQueueUpdate(session, null);
        publishAvailabilityUpdate(session);
        return DoctorSessionResponse.from(session);
    }

    /**
     * Calls the next waiting patient in number order, creates the consultation
     * record, broadcasts a live queue update, notifies the called patient, and
     * notifies the patient who is now 3 numbers away.
     */
    @Transactional
    public DoctorAppointmentResponse callNext(long userId, long sessionId) {
        Session session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, SESSION_IN_PROGRESS, "Session is not in progress");
        if (currentPatientInConsultation(session)) {
            throw conflict("Finish the current consultation first");
        }
        boolean isOnline = "ONLINE".equalsIgnoreCase(session.getSessionType());
        List<Appointment> candidates = isOnline
                ? appointments.findNextBookedForOnline(
                        sessionId, session.getCurrentAppointmentNumber(), PageRequest.of(0, 1))
                : appointments.findNextArrived(sessionId, PageRequest.of(0, 1));
        Appointment next = candidates
                .stream()
                .findFirst()
                .orElseThrow(() -> conflict(isOnline
                        ? "No patient is waiting to be called"
                        : "No arrived patient is waiting to be called"));

        OffsetDateTime now = OffsetDateTime.now(clock);
        next.setStatus(APPT_IN_CONSULTATION);
        appointments.saveAndFlush(next);

        if (consultations.findByAppointmentId(next.getId()).isEmpty()) {
            consultations.save(new Consultation(next.getId(), now));
        }

        session.setCurrentAppointmentNumber(next.getAppointmentNumber());
        sessions.saveAndFlush(session);

        publishQueueUpdate(session, next);
        notifyCalledPatient(session, next, now);
        notifyThreeAwayPatient(session, next, now);

        return DoctorAppointmentResponse.from(next);
    }

    /** BOOKED -> ARRIVED for physical sessions, while the session is OPEN, SCHEDULED, or IN_PROGRESS (BR-08). */
    @Transactional
    public DoctorAppointmentResponse markArrived(long userId, long sessionId, long appointmentId) {
        Session session = lockOwnedSession(userId, sessionId);
        if ("ONLINE".equalsIgnoreCase(session.getSessionType())) {
            throw conflict("Online appointments skip arrival check-in and start directly when called");
        }
        if (!SESSION_OPEN.equals(session.getStatus())
                && !SESSION_SCHEDULED.equals(session.getStatus())
                && !SESSION_IN_PROGRESS.equals(session.getStatus())) {
            throw conflict("Session is not open for check-in");
        }
        Appointment appointment = appointmentIn(sessionId, appointmentId);
        if (!APPT_BOOKED.equals(appointment.getStatus())) {
            throw conflict("Only a booked appointment can be marked arrived");
        }
        appointment.setStatus(APPT_ARRIVED);
        appointments.saveAndFlush(appointment);
        publishQueueUpdate(session, appointment);
        return DoctorAppointmentResponse.from(appointment);
    }

    /** IN_CONSULTATION -> COMPLETED, for the patient currently called. */
    @Transactional
    public DoctorAppointmentResponse completeCurrent(long userId, long sessionId, long appointmentId) {
        return finishCurrent(userId, sessionId, appointmentId, APPT_COMPLETED);
    }

    /**
     * Marks a patient NO_SHOW: either the patient currently IN_CONSULTATION, or an un-arrived
     * BOOKED patient in an IN_PROGRESS physical session (who never checked in at reception).
     */
    @Transactional
    public DoctorAppointmentResponse markNoShow(long userId, long sessionId, long appointmentId) {
        Session session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, SESSION_IN_PROGRESS, "Session is not in progress");
        Appointment appointment = appointmentIn(sessionId, appointmentId);
        boolean isCurrentInConsultation = APPT_IN_CONSULTATION.equals(appointment.getStatus())
                && Integer.valueOf(session.getCurrentAppointmentNumber())
                        .equals(appointment.getAppointmentNumber());
        boolean isUnarrivedPhysicalBooked = APPT_BOOKED.equals(appointment.getStatus())
                && "PHYSICAL".equalsIgnoreCase(session.getSessionType());
        if (!isCurrentInConsultation && !isUnarrivedPhysicalBooked) {
            throw conflict("Only the patient currently in consultation or an un-arrived physical booking can be marked NO_SHOW");
        }
        appointment.setStatus(APPT_NO_SHOW);
        appointments.saveAndFlush(appointment);
        if (isCurrentInConsultation) {
            consultations.findByAppointmentId(appointment.getId())
                    .ifPresent(consultation -> consultation.end(OffsetDateTime.now(clock)));
        }
        publishQueueUpdate(session, appointment);
        return DoctorAppointmentResponse.from(appointment);
    }

    /** IN_PROGRESS -> COMPLETED; transitions remaining waiting appointments to NO_SHOW. */
    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public DoctorSessionResponse endSession(long userId, long sessionId) {
        Session session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, SESSION_IN_PROGRESS, "Only an in-progress session can be ended");
        if (currentPatientInConsultation(session)) {
            throw conflict("Finish the current consultation first");
        }
        List<Appointment> remainingWaiting = appointments.findBySessionIdAndStatusInForUpdate(
                sessionId, WAITING_STATUSES);
        if (!remainingWaiting.isEmpty()) {
            for (Appointment waiting : remainingWaiting) {
                waiting.setStatus(APPT_NO_SHOW);
            }
            appointments.saveAll(remainingWaiting);
        }
        session.setStatus(SESSION_COMPLETED);
        sessions.saveAndFlush(session);
        publishQueueUpdate(session, null);
        publishAvailabilityUpdate(session);
        return DoctorSessionResponse.from(session);
    }

    private DoctorAppointmentResponse finishCurrent(
            long userId, long sessionId, long appointmentId, String outcome) {
        Session session = lockOwnedSession(userId, sessionId);
        requireSessionStatus(session, SESSION_IN_PROGRESS, "Session is not in progress");
        Appointment appointment = appointmentIn(sessionId, appointmentId);
        if (!APPT_IN_CONSULTATION.equals(appointment.getStatus())
                || !Integer.valueOf(session.getCurrentAppointmentNumber()).equals(appointment.getAppointmentNumber())) {
            throw conflict("Only the patient currently in consultation can be " + outcome);
        }
        appointment.setStatus(outcome);
        appointments.saveAndFlush(appointment);
        consultations.findByAppointmentId(appointment.getId())
                .ifPresent(consultation -> consultation.end(OffsetDateTime.now(clock)));
        publishQueueUpdate(session, appointment);
        return DoctorAppointmentResponse.from(appointment);
    }

    private void publishQueueUpdate(Session session, Appointment appointment) {
        if (eventPublisher == null) {
            return;
        }
        eventPublisher.publishEvent(new SessionQueueUpdateEvent(new SessionQueueUpdatePayload(
                session.getId(),
                session.getStatus(),
                session.getCurrentAppointmentNumber(),
                session.getDelayMinutes(),
                appointment == null ? null : appointment.getId(),
                appointment == null ? null : appointment.getAppointmentNumber(),
                appointment == null ? null : appointment.getStatus(),
                OffsetDateTime.now(clock))));
    }

    private void publishAvailabilityUpdate(Session session) {
        if (eventPublisher == null || session.getId() == null) {
            return;
        }
        Integer highestObj = appointments.findHighestAppointmentNumberForSession(session.getId());
        int highestNumber = highestObj != null ? highestObj : 0;
        int maxPatients = session.getMaxPatients() != null ? session.getMaxPatients() : 0;
        int remaining = SESSION_COMPLETED.equals(session.getStatus())
                ? 0
                : Math.max(0, maxPatients - highestNumber);
        long activeCount = appointments.countActiveBySessionIds(List.of(session.getId())).stream()
                .mapToLong(row -> row.getBookedCount() != null ? row.getBookedCount() : 0L)
                .sum();
        eventPublisher.publishEvent(new SessionAvailabilityUpdateEvent(new SessionAvailabilityUpdatePayload(
                session.getId(),
                session.getStatus(),
                maxPatients,
                highestNumber,
                activeCount,
                remaining,
                OffsetDateTime.now(clock))));
    }

    private void notifyCalledPatient(Session session, Appointment called, OffsetDateTime now) {
        if (patients == null || notifications == null) {
            return;
        }
        patients.findById(called.getPatientId()).ifPresent(patient -> {
            boolean isOnline = "ONLINE".equalsIgnoreCase(session.getSessionType());
            String type = isOnline ? "CONSULTATION_STARTED" : "APPOINTMENT_CALLED";
            String message = isOnline
                    ? "Your online consultation for appointment #" + called.getAppointmentNumber()
                            + " has started. You may join the private consultation room now."
                    : "Your appointment #" + called.getAppointmentNumber()
                            + " is now being called. Please proceed to the consultation room.";
            saveAndPublishNotification(patient, type, message, now);
        });
    }

    private void notifyThreeAwayPatient(Session session, Appointment called, OffsetDateTime now) {
        if (patients == null || notifications == null) {
            return;
        }
        List<Appointment> upcoming = appointments
                .findBySessionIdAndAppointmentNumberGreaterThanAndStatusInOrderByAppointmentNumberAsc(
                        session.getId(), called.getAppointmentNumber(), WAITING_STATUSES);
        if (upcoming.size() < 3) {
            return;
        }
        Appointment threeAway = upcoming.get(2);
        patients.findById(threeAway.getPatientId()).ifPresent(patient -> {
            String message = "You are 3 patients away for appointment #"
                    + threeAway.getAppointmentNumber()
                    + " (currently serving #" + called.getAppointmentNumber() + "). Please be ready.";
            saveAndPublishNotification(patient, "QUEUE_THREE_AWAY", message, now);
        });
    }

    private void saveAndPublishNotification(
            Patient patient, String type, String message, OffsetDateTime now) {
        if (patient.getUserId() == null) {
            return;
        }
        Notification saved = notifications.save(
                new Notification(patient.getUserId(), type, message, false, now));
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new UserNotificationEvent(
                    patient.getUserId(),
                    NotificationService.toResponse(saved)));
        }
    }

    private boolean currentPatientInConsultation(Session session) {
        if (session.getCurrentAppointmentNumber() == null || session.getCurrentAppointmentNumber() == 0) {
            return false;
        }
        Optional<Appointment> current = appointments.findFirstBySessionIdAndAppointmentNumber(
                session.getId(), session.getCurrentAppointmentNumber());
        return current.map(a -> APPT_IN_CONSULTATION.equals(a.getStatus())).orElse(false);
    }

    private Session lockOwnedSession(long userId, long sessionId) {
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

    private static void requireSessionStatus(Session session, String expected, String message) {
        if (!expected.equals(session.getStatus())) {
            throw conflict(message);
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
