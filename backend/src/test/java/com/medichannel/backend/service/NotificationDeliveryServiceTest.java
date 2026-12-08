package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.event.UserNotificationEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.NotificationRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;

class NotificationDeliveryServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

    private AppointmentRepository appointmentRepository;
    private NotificationRepository notificationRepository;
    private ApplicationEventPublisher eventPublisher;
    private NotificationDeliveryService service;

    @BeforeEach
    void setUp() {
        appointmentRepository = mock(AppointmentRepository.class);
        notificationRepository = mock(NotificationRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);

        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 12, 12, 18, 30, 0, 0, COLOMBO).toInstant(),
                COLOMBO);
        service = new NotificationDeliveryService(
                appointmentRepository, notificationRepository, eventPublisher, fixedClock);

        AtomicLong idSeq = new AtomicLong(700L);
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> {
                    Notification notification = invocation.getArgument(0);
                    setId(notification, idSeq.incrementAndGet());
                    return notification;
                });
        when(notificationRepository.findFirstByUserIdAndNotificationTypeAndMessage(any(), any(), any()))
                .thenReturn(Optional.empty());
    }

    @Test
    void queueProgressionNotifiesExactCalledAndThreeNumbersAwayRecipientsOnly() throws Exception {
        User u4 = createCustomer(40L);
        User u5 = createCustomer(41L);
        User u6 = createCustomer(42L);
        User u7 = createCustomer(43L);
        User u8 = createCustomer(44L);

        Session session = createSession(20L, "PHYSICAL");
        List<Appointment> active = List.of(
                createAppointment(104L, u4, session, 4, "ARRIVED"),
                createAppointment(105L, u5, session, 5, "BOOKED"),
                createAppointment(106L, u6, session, 6, "BOOKED"),
                createAppointment(107L, u7, session, 7, "BOOKED"),
                createAppointment(108L, u8, session, 8, "BOOKED"));

        when(appointmentRepository.findBySessionIdAndStatusInWithRecipients(eq(20L), any()))
                .thenReturn(active);

        List<Notification> delivered = service.notifyQueueProgressed(20L, 4);

        assertEquals(2, delivered.size());
        assertEquals(40L, delivered.get(0).getUser().getId());
        assertEquals(NotificationDeliveryService.TYPE_APPOINTMENT_CALLED, delivered.get(0).getNotificationType());
        assertEquals(43L, delivered.get(1).getUser().getId());
        assertEquals(NotificationDeliveryService.TYPE_THREE_NUMBERS_AWAY, delivered.get(1).getNotificationType());

        ArgumentCaptor<UserNotificationEvent> eventCaptor =
                ArgumentCaptor.forClass(UserNotificationEvent.class);
        verify(eventPublisher, times(2)).publishEvent(eventCaptor.capture());
        assertEquals(List.of(40L, 43L), eventCaptor.getAllValues().stream().map(UserNotificationEvent::userId).toList());
    }

    @Test
    void sessionDelayedAndCancelledNotifyOnlyActiveSessionRecipientsAndPreventDuplicatesOnRetry()
            throws Exception {
        User u1 = createCustomer(40L);
        User u2 = createCustomer(41L);
        Session session = createSession(20L, "PHYSICAL");

        List<Appointment> active = List.of(
                createAppointment(101L, u1, session, 1, "BOOKED"),
                createAppointment(102L, u2, session, 2, "ARRIVED"));

        when(appointmentRepository.findBySessionIdAndStatusInWithRecipients(eq(20L), any()))
                .thenReturn(active);

        List<Notification> firstDelay = service.notifySessionDelayed(20L, 25);
        assertEquals(2, firstDelay.size());
        assertEquals(NotificationDeliveryService.TYPE_SESSION_DELAYED, firstDelay.get(0).getNotificationType());
        assertTrue(firstDelay.get(0).getMessage().contains("25 minutes"));

        // Simulate retry: repository already has persisted rows for both users
        Notification existing1 = firstDelay.get(0);
        Notification existing2 = firstDelay.get(1);
        when(notificationRepository.findFirstByUserIdAndNotificationTypeAndMessage(
                40L, NotificationDeliveryService.TYPE_SESSION_DELAYED, existing1.getMessage()))
                .thenReturn(Optional.of(existing1));
        when(notificationRepository.findFirstByUserIdAndNotificationTypeAndMessage(
                41L, NotificationDeliveryService.TYPE_SESSION_DELAYED, existing2.getMessage()))
                .thenReturn(Optional.of(existing2));

        List<Notification> retryDelay = service.notifySessionDelayed(20L, 25);
        assertEquals(2, retryDelay.size());
        // Still only 2 saves & 2 events total — no duplicate visible notifications!
        verify(notificationRepository, times(2)).saveAndFlush(any(Notification.class));
        verify(eventPublisher, times(2)).publishEvent(any(UserNotificationEvent.class));

        List<Notification> cancelled = service.notifySessionCancelled(20L);
        assertEquals(2, cancelled.size());
        assertEquals(NotificationDeliveryService.TYPE_SESSION_CANCELLED, cancelled.get(0).getNotificationType());
    }

    @Test
    void consultationStartedNotifiesOnlyOnlineOwnerWithoutClinicalData() throws Exception {
        User owner = createCustomer(42L);
        Session onlineSession = createSession(20L, "ONLINE");
        Session physicalSession = createSession(21L, "PHYSICAL");
        Appointment onlineAppt = createAppointment(501L, owner, onlineSession, 3, "IN_CONSULTATION");
        Appointment physicalAppt = createAppointment(502L, owner, physicalSession, 4, "BOOKED");

        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(onlineAppt));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(502L))
                .thenReturn(Optional.of(physicalAppt));

        Optional<Notification> sent = service.notifyConsultationStarted(501L);
        assertTrue(sent.isPresent());
        assertEquals(42L, sent.get().getUser().getId());
        assertEquals(NotificationDeliveryService.TYPE_CONSULTATION_STARTED, sent.get().getNotificationType());
        assertFalse(sent.get().getMessage().contains("v1:"));

        Optional<Notification> skippedPhysical = service.notifyConsultationStarted(502L);
        assertTrue(skippedPhysical.isEmpty());
        verify(notificationRepository, times(1)).saveAndFlush(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void stompPublisherRoutesLiveNotificationStrictlyToRecipientTopic() {
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
        ObjectProvider<SimpMessagingTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(template);

        UserNotificationStompPublisher publisher = new UserNotificationStompPublisher(provider);
        publisher.onUserNotification(new UserNotificationEvent(
                42L, 701L, NotificationDeliveryService.TYPE_APPOINTMENT_CALLED, "It is now your turn."));

        ArgumentCaptor<CustomerNotificationResponse> payloadCaptor =
                ArgumentCaptor.forClass(CustomerNotificationResponse.class);
        verify(template).convertAndSend(eq("/topic/users/42/notifications"), payloadCaptor.capture());
        assertEquals(701L, payloadCaptor.getValue().notificationId());
        assertFalse(payloadCaptor.getValue().read());

        publisher.onUserNotification(null);
        verify(template, never()).convertAndSend(eq("/topic/users/43/notifications"), any(Object.class));
    }

    private static User createCustomer(Long id) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole("CUSTOMER");
        user.setActive(true);
        return user;
    }

    private static Session createSession(Long sessionId, String sessionType) throws Exception {
        Doctor doctor = new Doctor();
        setId(doctor, 10L);
        doctor.setDisplayName("Dr. Synthetic Specialist");

        Session session = new Session();
        setId(session, sessionId);
        session.setDoctor(doctor);
        session.setSessionDate(LocalDate.of(2026, 12, 12));
        session.setSessionType(sessionType);
        return session;
    }

    private static Appointment createAppointment(
            Long appointmentId,
            User user,
            Session session,
            int appointmentNumber,
            String status) throws Exception {
        Patient patient = new Patient();
        setId(patient, appointmentId + 1000);
        patient.setUser(user);

        Appointment appointment = new Appointment();
        setId(appointment, appointmentId);
        appointment.setPatient(patient);
        appointment.setSession(session);
        appointment.setAppointmentNumber(appointmentNumber);
        appointment.setBookingReference("MC-20261212-20-0" + appointmentNumber);
        appointment.setStatus(status);
        return appointment;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
