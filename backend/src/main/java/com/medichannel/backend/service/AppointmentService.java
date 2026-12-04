package com.medichannel.backend.service;

import com.medichannel.backend.dto.AppointmentResponse;
import com.medichannel.backend.dto.BookAppointmentRequest;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Payment;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.exception.AppointmentNotFoundException;
import com.medichannel.backend.exception.BookingConflictException;
import com.medichannel.backend.exception.PatientProfileMissingException;
import com.medichannel.backend.exception.SessionNotFoundException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SessionRepository.SessionDetailsProjection;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class AppointmentService {

        private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
        private static final List<String> ACTIVE_STATUSES = List.of("BOOKED", "ARRIVED", "IN_CONSULTATION");

        private final PatientRepository patientRepository;
        private final SessionRepository sessionRepository;
        private final AppointmentRepository appointmentRepository;
        private final PaymentRepository paymentRepository;
        private final Clock clock;

        @Autowired
        public AppointmentService(
                        PatientRepository patientRepository,
                        SessionRepository sessionRepository,
                        AppointmentRepository appointmentRepository,
                        PaymentRepository paymentRepository) {
                this(
                                patientRepository,
                                sessionRepository,
                                appointmentRepository,
                                paymentRepository,
                                Clock.systemUTC());
        }

        AppointmentService(
                        PatientRepository patientRepository,
                        SessionRepository sessionRepository,
                        AppointmentRepository appointmentRepository,
                        PaymentRepository paymentRepository,
                        Clock clock) {
                this.patientRepository = Objects.requireNonNull(patientRepository);
                this.sessionRepository = Objects.requireNonNull(sessionRepository);
                this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
                this.paymentRepository = Objects.requireNonNull(paymentRepository);
                this.clock = Objects.requireNonNull(clock);
        }

        @Transactional
        public AppointmentResponse book(Long authenticatedUserId, BookAppointmentRequest request) {
                Patient patient = patientRepository.findByUserId(authenticatedUserId)
                                .orElseThrow(PatientProfileMissingException::new);
                Session session = sessionRepository.findByIdForUpdate(request.sessionId())
                                .orElseThrow(SessionNotFoundException::new);

                validateBookableSession(session);
                LocalDateTime nowInColombo = LocalDateTime.ofInstant(clock.instant(), COLOMBO);
                LocalDateTime sessionStart = LocalDateTime.of(
                                session.getSessionDate(), session.getStartTime());
                long cutoffMinutes = "PHYSICAL".equals(session.getSessionType()) ? 60 : 30;
                if (!sessionStart.isAfter(nowInColombo.plusMinutes(cutoffMinutes))) {
                        throw new BookingConflictException("The booking cutoff has passed");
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

                Appointment appointment = new Appointment();
                appointment.setPatientId(patient.getId());
                appointment.setSessionId(session.getId());
                appointment.setAppointmentNumber(nextNumber);
                appointment.setBookingReference(UUID.randomUUID().toString());
                appointment.setStatus("BOOKED");
                appointment.setPaymentStatus("pending");
                appointment.setBookedAt(bookedAt);

                try {
                        appointmentRepository.saveAndFlush(appointment);
                } catch (DataIntegrityViolationException exception) {
                        if (isUniqueViolation(exception)) {
                                throw new BookingConflictException(
                                                "The booking conflicts with an existing appointment");
                        }
                        throw exception;
                }

                return toResponse(
                                appointment.getId(),
                                appointment.getSessionId(),
                                appointment.getBookingReference(),
                                appointment.getAppointmentNumber(),
                                appointment.getStatus(),
                                appointment.getPaymentStatus(),
                                appointment.getBookedAt(),
                                details);
        }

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

                Session session = sessionRepository.findById(appointment.getSessionId())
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
        }

        @Transactional(readOnly = true)
        public PageResponse<AppointmentResponse> findMyAppointments(
                        Long authenticatedUserId, int page, int size) {
                Patient patient = patientRepository.findByUserId(authenticatedUserId)
                                .orElseThrow(PatientProfileMissingException::new);
                Page<AppointmentRepository.AppointmentHistoryProjection> appointments = appointmentRepository
                                .findByPatientIdOrderByBookedAtDescIdDesc(
                                                patient.getId(), PageRequest.of(page, size));
                return PageResponse.from(appointments.map(AppointmentService::toResponse));
        }

        private static void validateBookableSession(Session session) {
                if (!"OPEN".equals(session.getStatus()) && !"SCHEDULED".equals(session.getStatus())) {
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

        private static AppointmentResponse toResponse(
                        AppointmentRepository.AppointmentHistoryProjection appointment) {
                return toResponse(
                                appointment.getAppointmentId(),
                                appointment.getSessionId(),
                                appointment.getBookingReference(),
                                appointment.getAppointmentNumber(),
                                appointment.getAppointmentStatus(),
                                appointment.getPaymentStatus(),
                                appointment.getBookedAt(),
                                appointment);
        }

        private static AppointmentResponse toResponse(
                        Long appointmentId,
                        Long sessionId,
                        String bookingReference,
                        Integer appointmentNumber,
                        String appointmentStatus,
                        String paymentStatus,
                        OffsetDateTime bookedAt,
                        SessionDetailsProjection session) {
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
                                session.getRoomLocation());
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
