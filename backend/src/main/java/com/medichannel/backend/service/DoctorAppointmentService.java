package com.medichannel.backend.service;

import com.medichannel.backend.dto.DoctorAppointmentQueueItem;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionQueueUpdatePayload;
import com.medichannel.backend.dto.UpdateAppointmentStatusRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.exception.AppointmentNotFoundException;
import com.medichannel.backend.exception.BookingConflictException;
import com.medichannel.backend.exception.DoctorProfileMissingException;
import com.medichannel.backend.exception.SessionNotFoundException;
import com.medichannel.backend.realtime.SessionQueueUpdateEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.SessionRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DoctorAppointmentService {

    private final DoctorRepository doctorRepository;
    private final SessionRepository sessionRepository;
    private final AppointmentRepository appointmentRepository;
    private final ConsultationRepository consultationRepository;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    public DoctorAppointmentService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            AppointmentRepository appointmentRepository) {
        this(
                doctorRepository,
                sessionRepository,
                appointmentRepository,
                null,
                Clock.systemUTC(),
                null);
    }

    public DoctorAppointmentService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            AppointmentRepository appointmentRepository,
            ApplicationEventPublisher eventPublisher) {
        this(
                doctorRepository,
                sessionRepository,
                appointmentRepository,
                null,
                Clock.systemUTC(),
                eventPublisher);
    }

    @Autowired
    public DoctorAppointmentService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            AppointmentRepository appointmentRepository,
            ConsultationRepository consultationRepository,
            ApplicationEventPublisher eventPublisher) {
        this(
                doctorRepository,
                sessionRepository,
                appointmentRepository,
                consultationRepository,
                Clock.systemUTC(),
                eventPublisher);
    }

    DoctorAppointmentService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            AppointmentRepository appointmentRepository,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this(
                doctorRepository,
                sessionRepository,
                appointmentRepository,
                null,
                clock,
                eventPublisher);
    }

    DoctorAppointmentService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            AppointmentRepository appointmentRepository,
            ConsultationRepository consultationRepository,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.consultationRepository = consultationRepository;
        this.clock = Objects.requireNonNull(clock);
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public PageResponse<DoctorAppointmentQueueItem> findSessionQueue(
            Long authenticatedUserId, Long sessionId, int page, int size) {
        Doctor doctor = findDoctor(authenticatedUserId);
        Session session = sessionRepository.findById(sessionId)
                .filter(row -> doctor.getId().equals(row.getDoctorId()))
                .orElseThrow(SessionNotFoundException::new);

        Page<AppointmentRepository.DoctorQueueProjection> queue =
                appointmentRepository.findDoctorQueue(
                        session.getId(),
                        doctor.getId(),
                        PageRequest.of(page, size));
        return PageResponse.from(queue.map(DoctorAppointmentService::toQueueItem));
    }

    @Transactional
    public void updateAppointmentStatus(
            Long authenticatedUserId,
            Long appointmentId,
            UpdateAppointmentStatusRequest request) {
        Doctor doctor = findDoctor(authenticatedUserId);
        Appointment appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(AppointmentNotFoundException::new);
        Session session = sessionRepository.findById(appointment.getSessionId())
                .filter(row -> doctor.getId().equals(row.getDoctorId()))
                .orElseThrow(AppointmentNotFoundException::new);

        String currentStatus = appointment.getStatus();
        String requestedStatus = request.status();
        if (!isAllowedTransition(session.getSessionType(), currentStatus, requestedStatus)) {
            throw new BookingConflictException("Invalid appointment status transition");
        }

        appointment.setStatus(requestedStatus);
        appointmentRepository.saveAndFlush(appointment);

        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if ("IN_CONSULTATION".equals(requestedStatus)) {
            if (consultationRepository != null
                    && consultationRepository.findByAppointmentId(appointment.getId()).isEmpty()) {
                consultationRepository.save(new Consultation(appointment.getId(), now));
            }
            if (appointment.getAppointmentNumber() != null) {
                session.setCurrentAppointmentNumber(appointment.getAppointmentNumber());
            }
            if ("OPEN".equals(session.getStatus()) || "SCHEDULED".equals(session.getStatus())) {
                session.setStatus("IN_PROGRESS");
            }
            sessionRepository.saveAndFlush(session);
        } else if ("COMPLETED".equals(requestedStatus) && consultationRepository != null) {
            consultationRepository.findByAppointmentId(appointment.getId())
                    .ifPresent(c -> {
                        if (c.getEndedAt() == null) {
                            c.end(now);
                            consultationRepository.save(c);
                        }
                    });
        }

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new SessionQueueUpdateEvent(new SessionQueueUpdatePayload(
                    session.getId(),
                    session.getStatus(),
                    session.getCurrentAppointmentNumber(),
                    session.getDelayMinutes(),
                    appointment.getId(),
                    appointment.getAppointmentNumber(),
                    appointment.getStatus(),
                    OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))));
        }
    }

    private Doctor findDoctor(Long authenticatedUserId) {
        return doctorRepository.findByUserId(authenticatedUserId)
                .orElseThrow(DoctorProfileMissingException::new);
    }

    private static boolean isAllowedTransition(
            String sessionType, String currentStatus, String requestedStatus) {
        if ("NO_SHOW".equals(requestedStatus)) {
            return ("PHYSICAL".equals(sessionType)
                            && ("BOOKED".equals(currentStatus) || "ARRIVED".equals(currentStatus)))
                    || ("ONLINE".equals(sessionType) && "BOOKED".equals(currentStatus));
        }
        if ("IN_CONSULTATION".equals(requestedStatus)) {
            return ("PHYSICAL".equals(sessionType) && "ARRIVED".equals(currentStatus))
                    || ("ONLINE".equals(sessionType) && "BOOKED".equals(currentStatus));
        }
        return "COMPLETED".equals(requestedStatus)
                && "IN_CONSULTATION".equals(currentStatus);
    }

    private static DoctorAppointmentQueueItem toQueueItem(
            AppointmentRepository.DoctorQueueProjection row) {
        return new DoctorAppointmentQueueItem(
                row.getAppointmentId(),
                row.getSessionId(),
                row.getPatientId(),
                row.getAppointmentNumber(),
                row.getAppointmentStatus(),
                row.getSessionType());
    }
}
