package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.medichannel.backend.dto.AppointmentCancellationResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.event.SessionAvailabilityChangedEvent;
import com.medichannel.backend.event.UserNotificationEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

class AppointmentCancellationServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

    private UserRepository userRepository;
    private AppointmentRepository appointmentRepository;
    private NotificationRepository notificationRepository;
    private ApplicationEventPublisher eventPublisher;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        appointmentRepository = mock(AppointmentRepository.class);
        notificationRepository = mock(NotificationRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);

        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> {
                    Notification n = invocation.getArgument(0);
                    setId(n, 701L);
                    return n;
                });
    }

    @Test
    void cancelsUnpaidAppointmentBeforeCutoffRetainsRecordPreservesNumberAndNotifiesOwnerOnly()
            throws Exception {
        // Session starts at 10:00 -> 3h cutoff is 07:00; test 1 second before cutoff (06:59:59)
        AppointmentCancellationService service = serviceAt(2026, 12, 10, 6, 59, 59);
        User owner = createCustomerUser(42L, true);
        Session session = createSession(20L, LocalDate.of(2026, 12, 10), LocalTime.of(10, 0), "OPEN", 15, 5);
        Appointment appointment = createAppointment(501L, owner, session, 4, "BOOKED", "PENDING");

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(appointmentRepository.findByIdAndPatientUserIdForUpdate(501L, 42L))
                .thenReturn(Optional.of(appointment));

        AppointmentCancellationResponse response = service.cancelMyAppointment(42L, 501L);

        assertEquals(501L, response.appointmentId());
        assertEquals(4, response.appointmentNumber());
        assertEquals("CANCELLED", response.status());
        assertEquals("PENDING", response.paymentStatus());
        assertNotNull(response.cancelledAt());

        // BR-11 & BR-03: record retained (never deleted) and allocated number never reused
        verify(appointmentRepository, never()).delete(any());
        verify(appointmentRepository, never()).deleteById(any());
        assertEquals(5, session.getNextAppointmentNumber());

        // Recipient-only notification without clinical data
        ArgumentCaptor<Notification> notifCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(notifCaptor.capture());
        assertEquals(42L, notifCaptor.getValue().getUser().getId());
        assertEquals("APPOINTMENT_CANCELLED", notifCaptor.getValue().getNotificationType());
        assertFalse(notifCaptor.getValue().getMessage().contains("v1:"));

        // Publishes availability + owner-only notification events
        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, org.mockito.Mockito.times(2)).publishEvent(eventCaptor.capture());
        List<Object> events = eventCaptor.getAllValues();
        assertTrue(events.stream().anyMatch(e -> e instanceof SessionAvailabilityChangedEvent sa
                && sa.sessionId().equals(20L) && sa.numbersRemaining() == 11));
        assertTrue(events.stream().anyMatch(e -> e instanceof UserNotificationEvent un
                && un.userId().equals(42L) && un.notificationId().equals(701L)));
    }

    @Test
    void allowsCancellationAtExactThreeHourBoundaryAndRejectsOneSecondAfter() throws Exception {
        User owner = createCustomerUser(42L, true);
        Session session = createSession(20L, LocalDate.of(2026, 12, 10), LocalTime.of(10, 0), "OPEN", 15, 5);
        Appointment exactBoundaryAppt = createAppointment(501L, owner, session, 4, "BOOKED", "PENDING");
        Appointment lateAppt = createAppointment(502L, owner, session, 5, "BOOKED", "PENDING");

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(appointmentRepository.findByIdAndPatientUserIdForUpdate(501L, 42L))
                .thenReturn(Optional.of(exactBoundaryAppt));
        when(appointmentRepository.findByIdAndPatientUserIdForUpdate(502L, 42L))
                .thenReturn(Optional.of(lateAppt));

        // Exact 07:00:00+05:30 (3h 00m 00s before 10:00) -> allowed
        AppointmentCancellationService atExactCutoff = serviceAt(2026, 12, 10, 7, 0, 0);
        AppointmentCancellationResponse response = atExactCutoff.cancelMyAppointment(42L, 501L);
        assertEquals("CANCELLED", response.status());

        // 07:00:01+05:30 (2h 59m 59s before 10:00) -> rejected
        AppointmentCancellationService afterCutoff = serviceAt(2026, 12, 10, 7, 0, 1);
        assertThrows(
                AppointmentCancellationService.CancellationWindowClosedException.class,
                () -> afterCutoff.cancelMyAppointment(42L, 502L));
    }

    @Test
    void rejectsPaidRepeatedAndNonBookedCancellations() throws Exception {
        AppointmentCancellationService service = serviceAt(2026, 12, 10, 6, 0, 0);
        User owner = createCustomerUser(42L, true);
        Session openSession = createSession(20L, LocalDate.of(2026, 12, 10), LocalTime.of(10, 0), "OPEN", 15, 5);

        Appointment paidAppt = createAppointment(501L, owner, openSession, 1, "BOOKED", "PAID");
        Appointment alreadyCancelled = createAppointment(502L, owner, openSession, 2, "CANCELLED", "PENDING");
        Appointment arrivedAppt = createAppointment(503L, owner, openSession, 3, "ARRIVED", "PENDING");

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(appointmentRepository.findByIdAndPatientUserIdForUpdate(501L, 42L))
                .thenReturn(Optional.of(paidAppt));
        when(appointmentRepository.findByIdAndPatientUserIdForUpdate(502L, 42L))
                .thenReturn(Optional.of(alreadyCancelled));
        when(appointmentRepository.findByIdAndPatientUserIdForUpdate(503L, 42L))
                .thenReturn(Optional.of(arrivedAppt));

        assertThrows(
                AppointmentCancellationService.PaidAppointmentCancellationException.class,
                () -> service.cancelMyAppointment(42L, 501L));
        assertThrows(
                AppointmentCancellationService.CancellationNotAllowedException.class,
                () -> service.cancelMyAppointment(42L, 502L));
        assertThrows(
                AppointmentCancellationService.CancellationNotAllowedException.class,
                () -> service.cancelMyAppointment(42L, 503L));

        verify(appointmentRepository, never()).saveAndFlush(any());
        verify(notificationRepository, never()).saveAndFlush(any());
    }

    @Test
    void deniesWrongOwnerAndInactiveCustomerWithoutPublishingEvents() throws Exception {
        AppointmentCancellationService service = serviceAt(2026, 12, 10, 6, 0, 0);
        User activeCustomer = createCustomerUser(42L, true);
        User inactiveCustomer = createCustomerUser(43L, false);

        when(userRepository.findById(42L)).thenReturn(Optional.of(activeCustomer));
        when(userRepository.findById(43L)).thenReturn(Optional.of(inactiveCustomer));
        when(appointmentRepository.findByIdAndPatientUserIdForUpdate(999L, 42L))
                .thenReturn(Optional.empty());

        assertThrows(
                AppointmentCancellationService.AppointmentNotFoundException.class,
                () -> service.cancelMyAppointment(42L, 999L));
        assertThrows(
                AccessDeniedException.class,
                () -> service.cancelMyAppointment(43L, 501L));

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void cancellationIsTransactionalAndNotificationUserIsJsonIgnored() throws Exception {
        Transactional tx = AppointmentCancellationService.class
                .getMethod("cancelMyAppointment", Long.class, Long.class)
                .getAnnotation(Transactional.class);
        assertTrue(tx != null);
        assertTrue(Notification.class.getMethod("getUser").isAnnotationPresent(JsonIgnore.class));
    }

    private AppointmentCancellationService serviceAt(
            int year, int month, int day, int hour, int minute, int second) {
        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(year, month, day, hour, minute, second, 0, COLOMBO).toInstant(),
                COLOMBO);
        return new AppointmentCancellationService(
                userRepository,
                appointmentRepository,
                notificationRepository,
                eventPublisher,
                fixedClock);
    }

    private static User createCustomerUser(Long id, boolean active) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole("CUSTOMER");
        user.setActive(active);
        return user;
    }

    private static Session createSession(
            Long id, LocalDate date, LocalTime start, String status, int maxPatients, int nextNum)
            throws Exception {
        Doctor doctor = new Doctor();
        setId(doctor, 10L);
        doctor.setDisplayName("Dr. Nimal Perera");

        Session session = new Session();
        setId(session, id);
        session.setDoctor(doctor);
        session.setSessionDate(date);
        session.setStartTime(start);
        session.setEndTime(start.plusHours(2));
        session.setStatus(status);
        session.setMaxPatients(maxPatients);
        session.setNextAppointmentNumber(nextNum);
        return session;
    }

    private static Appointment createAppointment(
            Long id, User user, Session session, int number, String status, String paymentStatus)
            throws Exception {
        Patient patient = new Patient();
        setId(patient, 100L);
        patient.setUser(user);

        Appointment appointment = new Appointment();
        setId(appointment, id);
        appointment.setPatient(patient);
        appointment.setSession(session);
        appointment.setAppointmentNumber(number);
        appointment.setBookingReference("MC-REF-" + id);
        appointment.setReasonCiphertext("v1:synthetic:encrypted");
        appointment.setStatus(status);
        appointment.setPaymentStatus(paymentStatus);
        return appointment;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
