package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    private static final long USER_ID = 24L;
    private static final long PATIENT_ID = 51L;
    private static final long SESSION_ID = 73L;
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-04T05:00:00Z"), ZoneOffset.UTC);

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private SessionRepository sessionRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PersonalDataEncryptionService personalDataEncryptionService;

    private AppointmentService service;
    private Patient patient;
    private Session session;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient()
                .when(personalDataEncryptionService.encrypt(any()))
                .thenAnswer(invocation -> "enc:" + invocation.getArgument(0, String.class));
        org.mockito.Mockito.lenient()
                .when(personalDataEncryptionService.decrypt(any()))
                .thenAnswer(invocation -> {
                    String value = invocation.getArgument(0, String.class);
                    return value.startsWith("enc:") ? value.substring(4) : value;
                });

        service = new AppointmentService(
                patientRepository,
                sessionRepository,
                appointmentRepository,
                paymentRepository,
                personalDataEncryptionService,
                CLOCK);

        patient = new Patient();
        patient.setId(PATIENT_ID);
        patient.setUserId(USER_ID);

        session = new Session();
        session.setId(SESSION_ID);
        session.setDoctorId(91L);
        session.setRoomId(12L);
        session.setSessionDate(LocalDate.of(2026, 12, 4));
        session.setStartTime(LocalTime.of(12, 0));
        session.setEndTime(LocalTime.of(14, 0));
        session.setSessionType("PHYSICAL");
        session.setMaxPatients(5);
        session.setMinutesPerPatient(15);
        session.setFee(new BigDecimal("2500.00"));
        session.setDelayMinutes(10);
        session.setStatus("OPEN");
    }

    @Test
    void successfulBookingUsesTheAuthenticatedCustomerAndPermanentMaximumNumberIncludingCancelled() {
        stubCustomerAndSession();
        when(sessionRepository.findDetailsById(SESSION_ID))
                .thenReturn(Optional.of(sessionDetails()));
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenAnswer(invocation -> {
                    Appointment appointment = invocation.getArgument(0);
                    appointment.setId(101L);
                    return appointment;
                });
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                PATIENT_ID,
                SESSION_ID,
                List.of("BOOKED", "ARRIVED", "IN_CONSULTATION")))
                .thenReturn(false);
        when(appointmentRepository.findHighestAppointmentNumberForSession(SESSION_ID))
                .thenReturn(4);

        AppointmentResponse response = service.book(
                USER_ID, new BookAppointmentRequest(SESSION_ID, "Chest discomfort follow-up"));

        ArgumentCaptor<Appointment> savedAppointment =
                ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentRepository).saveAndFlush(savedAppointment.capture());
        Appointment saved = savedAppointment.getValue();
        assertEquals(PATIENT_ID, saved.getPatientId());
        assertEquals(SESSION_ID, saved.getSessionId());
        assertEquals(5, saved.getAppointmentNumber());
        assertEquals("enc:Chest discomfort follow-up", saved.getReasonCiphertext());
        assertEquals("BOOKED", saved.getStatus());
        assertEquals("pending", saved.getPaymentStatus());
        assertEquals(OffsetDateTime.parse("2026-12-04T05:00:00Z"), saved.getBookedAt());
        assertNotNull(UUID.fromString(saved.getBookingReference()));

        assertEquals(101L, response.appointmentId());
        assertEquals(5, response.appointmentNumber());
        assertEquals("Chest discomfort follow-up", response.reason());
        assertEquals(saved.getBookingReference(), response.bookingReference());
        assertEquals(
                OffsetDateTime.parse("2026-12-04T13:10:00+05:30"),
                response.estimatedTime());
        assertEquals("BOOKED", response.status());
        assertEquals("pending", response.paymentStatus());
        assertEquals("Consultation Room 1", response.roomNumber());
        verify(sessionRepository).findByIdForUpdate(SESSION_ID);
        verify(appointmentRepository).findHighestAppointmentNumberForSession(SESSION_ID);
    }

    @Test
    void bookingRejectsSessionNotOpenForBooking() {
        stubCustomerAndSession();
        session.setStatus("IN_PROGRESS");

        assertThrows(
                BookingConflictException.class,
                () -> service.book(USER_ID, new BookAppointmentRequest(SESSION_ID, "Routine checkup")));

        verify(appointmentRepository, never()).saveAndFlush(any());
        verify(appointmentRepository, never())
                .findHighestAppointmentNumberForSession(any());
    }

    @Test
    void scheduledOnlineSessionWithoutARoomCanBeBooked() {
        stubCustomerAndSession();
        session.setStatus("SCHEDULED");
        session.setSessionType("ONLINE");
        session.setRoomId(null);
        session.setStartTime(LocalTime.of(11, 15));
        when(sessionRepository.findDetailsById(SESSION_ID))
                .thenReturn(Optional.of(new SessionDetails(
                        SESSION_ID,
                        LocalDate.of(2026, 12, 4),
                        LocalTime.of(11, 15),
                        LocalTime.of(12, 15),
                        "ONLINE",
                        "SCHEDULED",
                        5,
                        15,
                        new BigDecimal("2500.00"),
                        0,
                        91L,
                        "Dr Example",
                        "General Medicine",
                        null,
                        null,
                        null)));
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                eq(PATIENT_ID), eq(SESSION_ID), any()))
                .thenReturn(false);
        when(appointmentRepository.findHighestAppointmentNumberForSession(SESSION_ID))
                .thenReturn(0);
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenAnswer(invocation -> {
                    Appointment appointment = invocation.getArgument(0);
                    appointment.setId(102L);
                    return appointment;
                });

        AppointmentResponse response = service.book(
                USER_ID, new BookAppointmentRequest(SESSION_ID, "Online consultation"));

        assertEquals(1, response.appointmentNumber());
        assertEquals("ONLINE", response.sessionType());
        assertNull(response.roomId());
        assertNull(response.roomNumber());
    }

    @Test
    void physicalSessionWithoutRoomCannotBeBooked() {
        stubCustomerAndSession();
        session.setRoomId(null);

        assertThrows(
                BookingConflictException.class,
                () -> service.book(USER_ID, new BookAppointmentRequest(SESSION_ID, "Routine checkup")));

        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "PHYSICAL, 11:30",
        "ONLINE, 11:00"
    })
    void bookingRejectsAtThePhysicalAndOnlineCutoff(String type, String startTime) {
        stubCustomerAndSession();
        session.setSessionType(type);
        session.setStartTime(LocalTime.parse(startTime));
        if ("ONLINE".equals(type)) {
            session.setRoomId(null);
        }

        assertThrows(
                BookingConflictException.class,
                () -> service.book(USER_ID, new BookAppointmentRequest(SESSION_ID, "Routine checkup")));

        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void bookingRejectsWhenHighestNumberHasConsumedCapacity() {
        stubCustomerAndSession();
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                eq(PATIENT_ID), eq(SESSION_ID), any()))
                .thenReturn(false);
        when(appointmentRepository.findHighestAppointmentNumberForSession(SESSION_ID))
                .thenReturn(5);

        assertThrows(
                BookingConflictException.class,
                () -> service.book(USER_ID, new BookAppointmentRequest(SESSION_ID, "Routine checkup")));

        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void bookingRejectsASecondActiveAppointmentForTheSameCustomerAndSession() {
        stubCustomerAndSession();
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                eq(PATIENT_ID), eq(SESSION_ID), any()))
                .thenReturn(true);

        assertThrows(
                BookingConflictException.class,
                () -> service.book(USER_ID, new BookAppointmentRequest(SESSION_ID, "Routine checkup")));

        verify(appointmentRepository, never())
                .findHighestAppointmentNumberForSession(any());
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void customerHistoryUsesThePatientResolvedFromTheAuthenticatedUser() {
        when(patientRepository.findByUserId(USER_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.findByPatientIdOrderByBookedAtDescIdDesc(
                eq(PATIENT_ID), any(Pageable.class)))
                .thenReturn(Page.empty(PageRequest.of(0, 20)));

        PageResponse<AppointmentResponse> response =
                service.findMyAppointments(USER_ID, 0, 20);

        assertEquals(0, response.totalElements());
        verify(patientRepository).findByUserId(USER_ID);
        verify(appointmentRepository).findByPatientIdOrderByBookedAtDescIdDesc(
                PATIENT_ID, PageRequest.of(0, 20));
    }

    @Test
    void runningSessionReturnsLiveNowServingAndPatientsAheadAndDecryptedReason() {
        AppointmentRepository.AppointmentHistoryProjection row =
                org.mockito.Mockito.mock(AppointmentRepository.AppointmentHistoryProjection.class);
        when(row.getAppointmentId()).thenReturn(105L);
        when(row.getSessionId()).thenReturn(SESSION_ID);
        when(row.getBookingReference()).thenReturn("ref-105");
        when(row.getAppointmentNumber()).thenReturn(6);
        when(row.getAppointmentStatus()).thenReturn("ARRIVED");
        when(row.getPaymentStatus()).thenReturn("paid");
        when(row.getBookedAt()).thenReturn(OffsetDateTime.parse("2026-12-04T04:00:00Z"));
        when(row.getSessionDate()).thenReturn(LocalDate.of(2026, 12, 4));
        when(row.getStartTime()).thenReturn(LocalTime.of(12, 0));
        when(row.getEndTime()).thenReturn(LocalTime.of(14, 0));
        when(row.getSessionType()).thenReturn("PHYSICAL");
        when(row.getSessionStatus()).thenReturn("IN_PROGRESS");
        when(row.getMinutesPerPatient()).thenReturn(15);
        when(row.getDelayMinutes()).thenReturn(0);
        when(row.getFee()).thenReturn(new BigDecimal("2500.00"));
        when(row.getDoctorId()).thenReturn(91L);
        when(row.getDoctorName()).thenReturn("Dr Example");
        when(row.getSpecialisationName()).thenReturn("General Medicine");
        when(row.getReasonCiphertext()).thenReturn("enc:Follow-up check");
        when(row.getCurrentAppointmentNumber()).thenReturn(3);
        when(row.getPatientsAhead()).thenReturn(2);

        when(patientRepository.findByUserId(USER_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.findByPatientIdOrderByBookedAtDescIdDesc(
                PATIENT_ID, PageRequest.of(0, 20)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                        List.of(row), PageRequest.of(0, 20), 1));

        PageResponse<AppointmentResponse> response =
                service.findMyAppointments(USER_ID, 0, 20);

        AppointmentResponse item = response.content().getFirst();
        assertEquals("Follow-up check", item.reason());
        assertEquals(3, item.nowServing());
        assertEquals(2, item.patientsAhead());
    }

    @Test
    void bookingFailsClearlyWhenAuthenticatedCustomerHasNoPatientProfile() {
        when(patientRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());

        assertThrows(
                PatientProfileMissingException.class,
                () -> service.book(USER_ID, new BookAppointmentRequest(SESSION_ID, "Routine checkup")));

        verify(sessionRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void cancellationRetainsAppointmentNumberAndCancelsOptionalPendingTransaction() {
        Appointment appointment = cancellableAppointment();
        Payment payment = pendingPayment();
        stubCancellation(appointment);
        stubSession();
        when(paymentRepository.findByAppointmentIdForUpdate(appointment.getId()))
                .thenReturn(Optional.of(payment));

        service.cancel(USER_ID, appointment.getId());

        assertEquals("CANCELLED", appointment.getStatus());
        assertEquals("pending", appointment.getPaymentStatus());
        assertEquals(4, appointment.getAppointmentNumber());
        assertEquals(
                OffsetDateTime.parse("2026-12-04T10:30:00+05:30"),
                appointment.getCancelledAt());
        assertEquals("cancelled", payment.getPaymentStatus());
        verify(appointmentRepository).saveAndFlush(appointment);
        verify(paymentRepository).saveAndFlush(payment);
    }

    @Test
    void customerCannotCancelAnotherCustomersAppointment() {
        when(patientRepository.findByUserId(USER_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.findByIdAndPatientIdForUpdate(101L, PATIENT_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                AppointmentNotFoundException.class,
                () -> service.cancel(USER_ID, 101L));

        verify(paymentRepository, never()).findByAppointmentIdForUpdate(any());
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void paidAppointmentCannotBeCancelled() {
        Appointment appointment = cancellableAppointment();
        appointment.setPaymentStatus("paid");
        stubCancellation(appointment);

        assertThrows(
                BookingConflictException.class,
                () -> service.cancel(USER_ID, appointment.getId()));

        verify(paymentRepository, never()).findByAppointmentIdForUpdate(any());
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void cancellationIsAllowedBeforeTheThreeHourBoundary() {
        cancelAt(LocalDateTime.of(2026, 12, 4, 10, 59, 59));
    }

    @Test
    void cancellationIsAllowedExactlyAtTheThreeHourBoundary() {
        cancelAt(LocalDateTime.of(2026, 12, 4, 11, 0));
    }

    @Test
    void cancellationIsRejectedAfterTheThreeHourBoundary() {
        Appointment appointment = cancellableAppointment();
        appointment.setStatus("BOOKED");
        stubCancellation(appointment);
        stubSession();
        AppointmentService serviceAtBoundaryPlusOneSecond = serviceAt(
                LocalDateTime.of(2026, 12, 4, 11, 0, 1));

        assertThrows(
                BookingConflictException.class,
                () -> serviceAtBoundaryPlusOneSecond.cancel(USER_ID, appointment.getId()));

        verify(paymentRepository, never()).findByAppointmentIdForUpdate(any());
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void pendingAppointmentCannotCancelANonPendingPaymentTransaction() {
        Appointment appointment = cancellableAppointment();
        Payment paidTransaction = pendingPayment();
        paidTransaction.setPaymentStatus("paid");
        stubCancellation(appointment);
        stubSession();
        when(paymentRepository.findByAppointmentIdForUpdate(appointment.getId()))
                .thenReturn(Optional.of(paidTransaction));

        assertThrows(
                BookingConflictException.class,
                () -> service.cancel(USER_ID, appointment.getId()));

        assertEquals("BOOKED", appointment.getStatus());
        assertEquals("paid", paidTransaction.getPaymentStatus());
        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    private void cancelAt(LocalDateTime nowInColombo) {
        Appointment appointment = cancellableAppointment();
        stubCancellation(appointment);
        stubSession();
        AppointmentService serviceAtTime = serviceAt(nowInColombo);

        serviceAtTime.cancel(USER_ID, appointment.getId());

        assertEquals("CANCELLED", appointment.getStatus());
        assertEquals(4, appointment.getAppointmentNumber());
    }

    private AppointmentService serviceAt(LocalDateTime nowInColombo) {
        Clock clock = Clock.fixed(
                nowInColombo.atZone(ZoneId.of("Asia/Colombo")).toInstant(),
                ZoneOffset.UTC);
        return new AppointmentService(
                patientRepository,
                sessionRepository,
                appointmentRepository,
                paymentRepository,
                personalDataEncryptionService,
                clock);
    }

    private void stubCancellation(Appointment appointment) {
        session.setSessionDate(LocalDate.of(2026, 12, 4));
        session.setStartTime(LocalTime.of(14, 0));
        when(patientRepository.findByUserId(USER_ID)).thenReturn(Optional.of(patient));
        when(appointmentRepository.findByIdAndPatientIdForUpdate(
                        appointment.getId(), PATIENT_ID))
                .thenReturn(Optional.of(appointment));
    }

    private void stubSession() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
    }

    private Appointment cancellableAppointment() {
        Appointment appointment = new Appointment();
        appointment.setId(101L);
        appointment.setPatientId(PATIENT_ID);
        appointment.setSessionId(SESSION_ID);
        appointment.setAppointmentNumber(4);
        appointment.setStatus("BOOKED");
        appointment.setPaymentStatus("pending");
        return appointment;
    }

    private Payment pendingPayment() {
        Payment payment = new Payment();
        payment.setPaymentStatus("pending");
        return payment;
    }

        private void stubCustomerAndSession() {
        when(patientRepository.findByUserId(USER_ID)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(SESSION_ID))
                .thenReturn(Optional.of(session));
    }

    @Test
    void bookWalkInAllowsInProgressSessionPastOnlineCutoffAndRejectsEndedSessions() {
        // CLOCK is 2026-12-04T05:00:00Z = 10:30+05:30 Colombo.
        // Session starts at 10:00 and ends at 12:00 (already IN_PROGRESS, past 60m customer cutoff).
        session.setStartTime(LocalTime.of(10, 0));
        session.setEndTime(LocalTime.of(12, 0));
        session.setStatus("IN_PROGRESS");

        stubCustomerAndSession();
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                eq(PATIENT_ID), eq(SESSION_ID), any())).thenReturn(false);
        when(appointmentRepository.findHighestAppointmentNumberForSession(SESSION_ID)).thenReturn(2);
        when(sessionRepository.findDetailsById(SESSION_ID)).thenReturn(Optional.of(sessionDetails()));
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenAnswer(inv -> {
                    Appointment a = inv.getArgument(0, Appointment.class);
                    a.setId(909L);
                    return a;
                });

        AppointmentResponse response = service.bookWalkIn(
                USER_ID, new BookAppointmentRequest(SESSION_ID, "Walk-in fever"));
        assertEquals(3, response.appointmentNumber());
        assertEquals("BOOKED", response.status());

        // Customer self-booking on the same IN_PROGRESS session must still fail
        assertThrows(
                BookingConflictException.class,
                () -> service.book(USER_ID, new BookAppointmentRequest(SESSION_ID, "Self book")));

        // Walk-in on an already ended session must fail
        session.setEndTime(LocalTime.of(10, 15));
        assertThrows(
                BookingConflictException.class,
                () -> service.bookWalkIn(USER_ID, new BookAppointmentRequest(SESSION_ID, "Too late")));
    }

    private static SessionRepository.SessionDetailsProjection sessionDetails() {
        return new SessionDetails(
                SESSION_ID,
                LocalDate.of(2026, 12, 4),
                LocalTime.of(12, 0),
                LocalTime.of(14, 0),
                "PHYSICAL",
                "OPEN",
                5,
                15,
                new BigDecimal("2500.00"),
                10,
                91L,
                "Dr Example",
                "General Medicine",
                12L,
                "Consultation Room 1",
                "Colombo");
    }

    private record SessionDetails(
            Long getSessionId,
            LocalDate getSessionDate,
            LocalTime getStartTime,
            LocalTime getEndTime,
            String getSessionType,
            String getSessionStatus,
            Integer getMaxPatients,
            Integer getMinutesPerPatient,
            BigDecimal getFee,
            Integer getDelayMinutes,
            Long getDoctorId,
            String getDoctorName,
            String getSpecialisationName,
            Long getRoomId,
            String getRoomNumber,
            String getRoomLocation)
            implements SessionRepository.SessionDetailsProjection {
    }
}
