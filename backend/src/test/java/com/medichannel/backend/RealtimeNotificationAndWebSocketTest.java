package com.medichannel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.AppointmentResponse;
import com.medichannel.backend.dto.BookAppointmentRequest;
import com.medichannel.backend.dto.CancelManagerSessionRequest;
import com.medichannel.backend.dto.DelayManagerSessionRequest;
import com.medichannel.backend.dto.NotificationResponse;
import com.medichannel.backend.dto.SessionAvailabilityUpdatePayload;
import com.medichannel.backend.dto.SessionQueueUpdatePayload;
import com.medichannel.backend.dto.UpdateAppointmentStatusRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.realtime.RealtimeEventListener;
import com.medichannel.backend.realtime.SessionAvailabilityUpdateEvent;
import com.medichannel.backend.realtime.SessionQueueUpdateEvent;
import com.medichannel.backend.realtime.UserNotificationEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.security.WebSocketAuthChannelInterceptor;
import com.medichannel.backend.service.AppointmentService;
import com.medichannel.backend.service.DoctorAppointmentService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.ManagerReceptionService;
import com.medichannel.backend.service.ManagerSessionService;
import com.medichannel.backend.service.PersonalDataEncryptionService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class RealtimeNotificationAndWebSocketTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private RevokedTokenService revokedTokenService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private SessionRepository sessionRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private SpecialisationRepository specialisationRepository;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PersonalDataEncryptionService personalDataEncryptionService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private MessageChannel outboundChannel;

    private WebSocketAuthChannelInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new WebSocketAuthChannelInterceptor(
                jwtService,
                revokedTokenService,
                userRepository,
                patientRepository,
                appointmentRepository,
                sessionRepository,
                doctorRepository);
    }

    @Test
    void unauthenticatedStompConnectIsRejected() throws Exception {
        Message<byte[]> missingAuth = connectFrame(null);
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(missingAuth, outboundChannel));

        Message<byte[]> nonBearer = connectFrame("Basic abc123");
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(nonBearer, outboundChannel));

        when(jwtService.validateToken("revoked-jwt")).thenReturn(new JWTClaimsSet.Builder()
                .subject("101")
                .jwtID("jti-revoked")
                .expirationTime(Date.from(Instant.parse("2099-01-01T00:00:00Z")))
                .claim("role", "CUSTOMER")
                .build());
        when(revokedTokenService.isRevoked("jti-revoked")).thenReturn(true);

        Message<byte[]> revokedConnect = connectFrame("Bearer revoked-jwt");
        assertThrows(AccessDeniedException.class, () -> interceptor.preSend(revokedConnect, outboundChannel));
    }

    @Test
    void validConnectAndCrossUserOrUnauthorizedSubscriptionsAreEnforced() throws Exception {
        when(jwtService.validateToken("valid-jwt")).thenReturn(new JWTClaimsSet.Builder()
                .subject("101")
                .jwtID("jti-101")
                .expirationTime(Date.from(Instant.parse("2099-01-01T00:00:00Z")))
                .claim("role", "CUSTOMER")
                .build());
        when(revokedTokenService.isRevoked("jti-101")).thenReturn(false);
        when(userRepository.findAuthenticationViewById(101L))
                .thenReturn(Optional.of(new AuthenticatedUserView("CUSTOMER", AccountStatus.ACTIVE)));

        Message<?> connected = interceptor.preSend(connectFrame("Bearer valid-jwt"), outboundChannel);
        StompHeaderAccessor connectedAccessor = StompHeaderAccessor.wrap(connected);
        assertTrue(connectedAccessor.getUser() instanceof UsernamePasswordAuthenticationToken);

        UsernamePasswordAuthenticationToken customer101 = authFor(101L, "ROLE_CUSTOMER");
        UsernamePasswordAuthenticationToken manager500 = authFor(500L, "ROLE_MANAGER");

        // Own user notification queue allowed; another user's explicit notification queue rejected
        interceptor.preSend(subscribeFrame("/user/queue/notifications", customer101), outboundChannel);
        interceptor.preSend(subscribeFrame("/user/101/queue/notifications", customer101), outboundChannel);
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(
                        subscribeFrame("/user/202/queue/notifications", customer101), outboundChannel));

        // Session availability topic allowed for authenticated clients; arbitrary topics denied
        interceptor.preSend(subscribeFrame("/topic/sessions/10/availability", customer101), outboundChannel);
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(subscribeFrame("/topic/internal/secrets", customer101), outboundChannel));

        // Session queue topic requires enrolled appointment for customers
        Patient patient101 = new Patient();
        patient101.setId(55L);
        patient101.setUserId(101L);
        when(patientRepository.findByUserId(101L)).thenReturn(Optional.of(patient101));
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                eq(55L), eq(10L), anyList()))
                .thenReturn(true)
                .thenReturn(false);

        interceptor.preSend(subscribeFrame("/topic/sessions/10/queue", customer101), outboundChannel);
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(subscribeFrame("/topic/sessions/10/queue", customer101), outboundChannel));

        when(sessionRepository.existsById(10L)).thenReturn(true);
        interceptor.preSend(subscribeFrame("/topic/sessions/10/queue", manager500), outboundChannel);

        // Clients cannot SEND directly to broker /topic or /user destinations to forge events
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(sendFrame("/topic/sessions/10/queue", manager500), outboundChannel));
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(sendFrame("/user/101/queue/notifications", customer101), outboundChannel));
        // Unknown /app destinations are also rejected
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(sendFrame("/app/unknown/action", customer101), outboundChannel));
    }

    @Test
    void consultationWebSocketEnforcesBr09RoomLifecycleAndOnlineType() {
        UsernamePasswordAuthenticationToken customer101 = authFor(101L, "ROLE_CUSTOMER");

        Patient patient101 = new Patient();
        patient101.setId(55L);
        patient101.setUserId(101L);

        Session onlineSession = new Session();
        onlineSession.setId(10L);
        onlineSession.setSessionType("ONLINE");

        Appointment appt = new Appointment();
        appt.setId(77L);
        appt.setPatientId(55L);
        appt.setSessionId(10L);
        appt.setStatus("BOOKED");

        when(patientRepository.findByUserId(101L)).thenReturn(Optional.of(patient101));
        when(appointmentRepository.findByIdAndPatientId(77L, 55L)).thenReturn(Optional.of(appt));
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(onlineSession));

        // BR-09: cannot subscribe or send typing before doctor starts the appointment
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(subscribeFrame("/topic/consultations/77/messages", customer101), outboundChannel));
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(sendFrame("/app/consultations/77/typing", customer101), outboundChannel));

        // Once IN_CONSULTATION, subscribe and typing are allowed
        appt.setStatus("IN_CONSULTATION");
        interceptor.preSend(subscribeFrame("/topic/consultations/77/messages", customer101), outboundChannel);
        interceptor.preSend(sendFrame("/app/consultations/77/typing", customer101), outboundChannel);

        // Once COMPLETED, subscribe stays readable but typing send is denied
        appt.setStatus("COMPLETED");
        interceptor.preSend(subscribeFrame("/topic/consultations/77/messages", customer101), outboundChannel);
        assertThrows(
                AccessDeniedException.class,
                () -> interceptor.preSend(sendFrame("/app/consultations/77/typing", customer101), outboundChannel));
    }

    @Test
    void delayAndCancelPersistAndPublishNotificationsOnlyToAffectedSessionPatients() {
        ManagerSessionService sessionService = new ManagerSessionService(
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                roomRepository,
                appointmentRepository,
                auditLogRepository,
                patientRepository,
                notificationRepository,
                eventPublisher);

        Doctor doctor = new Doctor();
        ReflectionTestUtils.setField(doctor, "id", 12L);
        doctor.setSpecialisationId(2L);
        doctor.setDisplayName("Dr Kavinda");
        doctor.setActive(true);

        Room room = new Room();
        ReflectionTestUtils.setField(room, "id", 3L);
        room.setRoomNumber("R-101");

        Specialisation spec = new Specialisation();
        ReflectionTestUtils.setField(spec, "id", 2L);
        spec.setName("Cardiology");

        Session session = new Session();
        session.setId(10L);
        session.setDoctorId(12L);
        session.setRoomId(3L);
        session.setSessionDate(LocalDate.of(2026, 12, 18));
        session.setStartTime(LocalTime.of(9, 0));
        session.setEndTime(LocalTime.of(11, 0));
        session.setSessionType("PHYSICAL");
        session.setMaxPatients(10);
        session.setMinutesPerPatient(15);
        session.setFee(new BigDecimal("2500.00"));
        session.setDelayMinutes(0);
        session.setCurrentAppointmentNumber(1);
        session.setStatus("SCHEDULED");

        Appointment apptOne = new Appointment();
        apptOne.setId(1001L);
        apptOne.setSessionId(10L);
        apptOne.setPatientId(501L);
        apptOne.setAppointmentNumber(1);
        apptOne.setStatus("BOOKED");
        apptOne.setReasonCiphertext("SECRET_CLINICAL_NOTE");

        Appointment apptTwo = new Appointment();
        apptTwo.setId(1002L);
        apptTwo.setSessionId(10L);
        apptTwo.setPatientId(502L);
        apptTwo.setAppointmentNumber(2);
        apptTwo.setStatus("ARRIVED");
        apptTwo.setReasonCiphertext("ANOTHER_CLINICAL_NOTE");

        Patient patientOne = new Patient();
        patientOne.setId(501L);
        patientOne.setUserId(2001L);
        Patient patientTwo = new Patient();
        patientTwo.setId(502L);
        patientTwo.setUserId(2002L);

        when(sessionRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(session));
        when(sessionRepository.saveAndFlush(any(Session.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appointmentRepository.findBySessionIdAndStatusInForUpdate(eq(10L), anyList()))
                .thenReturn(List.of(apptOne, apptTwo));
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(doctor));
        when(roomRepository.findById(3L)).thenReturn(Optional.of(room));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(spec));
        when(patientRepository.findAllById(Set.of(501L, 502L)))
                .thenReturn(List.of(patientOne, patientTwo));
        when(notificationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        sessionService.delaySession(
                10L,
                new DelayManagerSessionRequest(20, "Emergency surgery"),
                900L,
                "127.0.0.1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> delaySavedCaptor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(delaySavedCaptor.capture());
        List<Notification> savedNotifications = delaySavedCaptor.getValue();
        assertEquals(2, savedNotifications.size());
        assertEquals(Set.of(2001L, 2002L),
                Set.of(savedNotifications.get(0).getUserId(), savedNotifications.get(1).getUserId()));
        assertEquals("SESSION_DELAYED", savedNotifications.get(0).getNotificationType());
        assertTrue(savedNotifications.get(0).getMessage().contains("09:20"));
        assertTrue(savedNotifications.get(1).getMessage().contains("09:35"));
        assertFalse(savedNotifications.get(0).getMessage().contains("CLINICAL"));
        assertFalse(savedNotifications.get(1).getMessage().contains("CLINICAL"));

        ArgumentCaptor<Object> delayEventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(3)).publishEvent(delayEventCaptor.capture());
        List<UserNotificationEvent> notificationEvents = delayEventCaptor.getAllValues().stream()
                .filter(UserNotificationEvent.class::isInstance)
                .map(UserNotificationEvent.class::cast)
                .toList();
        assertEquals(2, notificationEvents.size());
        assertTrue(notificationEvents.stream().noneMatch(e -> e.recipientUserId().equals(9999L)));

        // Cancel session notifies affected patients and sets availability remainingSlots to 0
        when(appointmentRepository.findHighestAppointmentNumberForSession(10L)).thenReturn(2);
        sessionService.cancelSession(
                10L,
                new CancelManagerSessionRequest("Doctor unavailable"),
                900L,
                "127.0.0.1");

        ArgumentCaptor<Object> allEventsCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(7)).publishEvent(allEventsCaptor.capture());
        List<SessionAvailabilityUpdateEvent> availabilityEvents = allEventsCaptor.getAllValues().stream()
                .filter(SessionAvailabilityUpdateEvent.class::isInstance)
                .map(SessionAvailabilityUpdateEvent.class::cast)
                .toList();
        assertEquals(1, availabilityEvents.size());
        assertEquals(0, availabilityEvents.get(0).payload().remainingSlots());
        assertEquals("CANCELLED", availabilityEvents.get(0).payload().sessionStatus());
    }

    @Test
    void arrivalConsultationStatusAndBookingPublishQueueAndAvailabilityEvents() {
        AppointmentService appointmentService = new AppointmentService(
                patientRepository,
                sessionRepository,
                appointmentRepository,
                paymentRepository,
                personalDataEncryptionService,
                eventPublisher);

        ManagerReceptionService receptionService = new ManagerReceptionService(
                appointmentRepository,
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                roomRepository,
                patientRepository,
                paymentRepository,
                auditLogRepository,
                personalDataEncryptionService,
                appointmentService,
                eventPublisher);

        DoctorAppointmentService doctorService = new DoctorAppointmentService(
                doctorRepository,
                sessionRepository,
                appointmentRepository,
                eventPublisher);

        Session session = new Session();
        session.setId(44L);
        session.setDoctorId(12L);
        session.setRoomId(3L);
        session.setSessionDate(LocalDate.now().plusDays(3));
        session.setStartTime(LocalTime.of(10, 0));
        session.setEndTime(LocalTime.of(12, 0));
        session.setSessionType("PHYSICAL");
        session.setMaxPatients(10);
        session.setMinutesPerPatient(15);
        session.setFee(new BigDecimal("2500.00"));
        session.setDelayMinutes(0);
        session.setCurrentAppointmentNumber(0);
        session.setStatus("SCHEDULED");

        Patient patient = new Patient();
        patient.setId(77L);
        patient.setUserId(301L);
        patient.setFullNameCiphertext("enc-name");
        patient.setPhoneCiphertext("enc-phone");

        when(patientRepository.findByUserId(301L)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(44L)).thenReturn(Optional.of(session));
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(eq(77L), eq(44L), anyList()))
                .thenReturn(false);
        when(appointmentRepository.findHighestAppointmentNumberForSession(44L)).thenReturn(2);
        when(sessionRepository.findDetailsById(44L)).thenReturn(Optional.of(new SimpleSessionDetails(
                44L, session.getSessionDate(), session.getStartTime(), session.getEndTime(),
                "PHYSICAL", "SCHEDULED", 10, 15, session.getFee(), 0,
                12L, "Dr Kavinda", "Cardiology", 3L, "R-101", "Level 1")));
        when(personalDataEncryptionService.encrypt(any())).thenReturn("enc-reason");
        when(personalDataEncryptionService.decrypt("enc-name")).thenReturn("Nimal Silva");
        when(personalDataEncryptionService.decrypt("enc-phone")).thenReturn("0771234567");
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(inv -> {
            Appointment a = inv.getArgument(0);
            if (a.getId() == null) {
                a.setId(801L);
            }
            return a;
        });
        when(appointmentRepository.countActiveBySessionIds(List.of(44L)))
                .thenReturn(List.of(new SimpleBookedCount(44L, 3L)));

        AppointmentResponse booked = appointmentService.book(
                301L, new BookAppointmentRequest(44L, "Follow up"));
        assertEquals(3, booked.appointmentNumber());

        Appointment bookedEntity = new Appointment();
        bookedEntity.setId(801L);
        bookedEntity.setSessionId(44L);
        bookedEntity.setPatientId(77L);
        bookedEntity.setAppointmentNumber(3);
        bookedEntity.setStatus("BOOKED");
        bookedEntity.setPaymentStatus("pending");

        Doctor doctor = new Doctor();
        ReflectionTestUtils.setField(doctor, "id", 12L);
        doctor.setSpecialisationId(2L);
        doctor.setDisplayName("Dr Kavinda");

        when(appointmentRepository.findByIdForUpdate(801L)).thenReturn(Optional.of(bookedEntity));
        when(sessionRepository.findById(44L)).thenReturn(Optional.of(session));
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(doctor));
        when(patientRepository.findById(77L)).thenReturn(Optional.of(patient));
        when(doctorRepository.findByUserId(99L)).thenReturn(Optional.of(doctor));
        when(sessionRepository.saveAndFlush(any(Session.class))).thenAnswer(inv -> inv.getArgument(0));

        receptionService.markArrived(801L, 900L, "127.0.0.1");
        doctorService.updateAppointmentStatus(99L, 801L, new UpdateAppointmentStatusRequest("IN_CONSULTATION"));

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(3)).publishEvent(captor.capture());

        SessionAvailabilityUpdateEvent availabilityEvent = captor.getAllValues().stream()
                .filter(SessionAvailabilityUpdateEvent.class::isInstance)
                .map(SessionAvailabilityUpdateEvent.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(7, availabilityEvent.payload().remainingSlots());
        assertEquals(3L, availabilityEvent.payload().bookedCount());

        List<SessionQueueUpdateEvent> queueEvents = captor.getAllValues().stream()
                .filter(SessionQueueUpdateEvent.class::isInstance)
                .map(SessionQueueUpdateEvent.class::cast)
                .toList();
        assertEquals(2, queueEvents.size());
        assertEquals("ARRIVED", queueEvents.get(0).payload().updatedAppointmentStatus());
        assertEquals("IN_CONSULTATION", queueEvents.get(1).payload().updatedAppointmentStatus());
        assertEquals(3, queueEvents.get(1).payload().currentAppointmentNumber());
        assertEquals("IN_PROGRESS", queueEvents.get(1).payload().sessionStatus());
    }

    @Test
    void afterCommitListenerPublishesOnCommitAndEmitsZeroEventsOnRollback() {
        SimpMessagingTemplate messagingTemplate = mock(SimpMessagingTemplate.class);

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(SimpMessagingTemplate.class, () -> messagingTemplate);
            context.register(TxRealtimeTestConfig.class);
            context.refresh();

            TransactionTemplate txTemplate =
                    new TransactionTemplate(context.getBean(PlatformTransactionManager.class));

            NotificationResponse notification = new NotificationResponse(
                    50L,
                    "SESSION_DELAYED",
                    "Session delayed by 15 minutes",
                    false,
                    OffsetDateTime.of(2026, 12, 18, 9, 0, 0, 0, ZoneOffset.UTC));

            // 1. Rolled-back transaction must publish ZERO WebSocket messages
            assertThrows(IllegalStateException.class, () -> txTemplate.executeWithoutResult(status -> {
                context.publishEvent(new SessionQueueUpdateEvent(new SessionQueueUpdatePayload(
                        10L, "IN_PROGRESS", 2, 15, 100L, 2, "IN_CONSULTATION",
                        notification.createdAt())));
                context.publishEvent(new SessionAvailabilityUpdateEvent(new SessionAvailabilityUpdatePayload(
                        10L, "IN_PROGRESS", 10, 2, 2L, 8, notification.createdAt())));
                context.publishEvent(new UserNotificationEvent(2001L, notification));
                throw new IllegalStateException("Simulated rollback");
            }));

            verifyNoInteractions(messagingTemplate);

            // 2. Committed transaction delivers all three post-commit destinations
            txTemplate.executeWithoutResult(status -> {
                context.publishEvent(new SessionQueueUpdateEvent(new SessionQueueUpdatePayload(
                        10L, "IN_PROGRESS", 2, 15, 100L, 2, "IN_CONSULTATION",
                        notification.createdAt())));
                context.publishEvent(new SessionAvailabilityUpdateEvent(new SessionAvailabilityUpdatePayload(
                        10L, "IN_PROGRESS", 10, 2, 2L, 8, notification.createdAt())));
                context.publishEvent(new UserNotificationEvent(2001L, notification));
            });

            verify(messagingTemplate).convertAndSend(
                    eq("/topic/sessions/10/queue"),
                    any(SessionQueueUpdatePayload.class));
            verify(messagingTemplate).convertAndSend(
                    eq("/topic/sessions/10/availability"),
                    any(SessionAvailabilityUpdatePayload.class));
            verify(messagingTemplate).convertAndSendToUser(
                    eq("2001"),
                    eq("/queue/notifications"),
                    eq(notification));
            verify(messagingTemplate, never()).convertAndSendToUser(
                    eq("9999"),
                    eq("/queue/notifications"),
                    any());
        }
    }

    private static Message<byte[]> connectFrame(String authorizationHeader) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setLeaveMutable(true);
        if (authorizationHeader != null) {
            accessor.setNativeHeader("Authorization", authorizationHeader);
        }
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static Message<byte[]> subscribeFrame(
            String destination,
            UsernamePasswordAuthenticationToken user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination(destination);
        accessor.setUser(user);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static Message<byte[]> sendFrame(
            String destination,
            UsernamePasswordAuthenticationToken user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
        accessor.setDestination(destination);
        accessor.setUser(user);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static UsernamePasswordAuthenticationToken authFor(long userId, String role) {
        return new UsernamePasswordAuthenticationToken(
                userId,
                null,
                List.of(new SimpleGrantedAuthority(role)));
    }

    @Configuration
    @EnableTransactionManagement
    static class TxRealtimeTestConfig {

        @Bean
        PlatformTransactionManager transactionManager() {
            return new InMemoryTransactionManager();
        }

        @Bean
        RealtimeEventListener realtimeEventListener(
                ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider) {
            return new RealtimeEventListener(messagingTemplateProvider);
        }
    }

    static class InMemoryTransactionManager extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // No-op in-memory transaction begin for AFTER_COMMIT listener verification
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            // No-op in-memory transaction commit for AFTER_COMMIT listener verification
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // No-op in-memory transaction rollback for AFTER_COMMIT listener verification
        }
    }

    private record SimpleBookedCount(Long getSessionId, Long getBookedCount)
            implements AppointmentRepository.SessionBookedCountProjection {
    }

    private record SimpleSessionDetails(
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
