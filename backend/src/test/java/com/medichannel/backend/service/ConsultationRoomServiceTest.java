package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.dto.ConsultationChatMessageResponse;
import com.medichannel.backend.dto.CustomerConsultationRoomResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.ChatMessage;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ChatMessageRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

class ConsultationRoomServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final String TEST_AES_KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private UserRepository userRepository;
    private AppointmentRepository appointmentRepository;
    private ConsultationRepository consultationRepository;
    private ChatMessageRepository chatMessageRepository;
    private PersonalDataEncryptionService encryptionService;
    private ConsultationRoomService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        appointmentRepository = mock(AppointmentRepository.class);
        consultationRepository = mock(ConsultationRepository.class);
        chatMessageRepository = mock(ChatMessageRepository.class);

        EmailEncryptionProperties properties = new EmailEncryptionProperties(TEST_AES_KEY);
        encryptionService = new PersonalDataEncryptionService(new EmailEncryptionService(properties));

        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 12, 12, 18, 15, 0, 0, COLOMBO).toInstant(),
                COLOMBO);
        service = new ConsultationRoomService(
                userRepository,
                appointmentRepository,
                consultationRepository,
                chatMessageRepository,
                encryptionService,
                fixedClock);

        when(chatMessageRepository.saveAndFlush(any(ChatMessage.class)))
                .thenAnswer(invocation -> {
                    ChatMessage message = invocation.getArgument(0);
                    setId(message, 901L);
                    return message;
                });
    }

    @Test
    void returnsNotStartedRoomAndBlocksSendingBeforeDoctorStartsConsultation() throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User doctorUser = createUser(77L, "DOCTOR", true);
        Appointment appointment = createOnlineAppointment(501L, patientUser, doctorUser, "BOOKED");

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(appointment));
        when(consultationRepository.findByAppointmentId(501L)).thenReturn(Optional.empty());

        CustomerConsultationRoomResponse room = service.getCustomerConsultationRoom(42L, 501L);

        assertEquals(501L, room.appointmentId());
        assertEquals("NOT_STARTED", room.roomStatus());
        assertFalse(room.canJoin());
        assertFalse(room.canSendMessages());
        assertTrue(room.messages().isEmpty());
        verify(chatMessageRepository, never()).findByAppointmentIdOrderBySentAtAsc(any());

        assertThrows(
                ConsultationRoomService.ConsultationNotStartedException.class,
                () -> service.sendConsultationMessage(42L, "CUSTOMER", 501L, "Hello doctor"));
        assertThrows(
                ConsultationRoomService.ConsultationNotStartedException.class,
                () -> service.authorizeStompSubscribe(42L, "CUSTOMER", 501L));
        assertThrows(
                ConsultationRoomService.ConsultationNotStartedException.class,
                () -> service.authorizeStompSend(42L, "CUSTOMER", 501L));
    }

    @Test
    void opensRoomDecryptsHistoryAndEncryptsMessagesWithAes256Gcm() throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User doctorUser = createUser(77L, "DOCTOR", true);
        Appointment appointment = createOnlineAppointment(501L, patientUser, doctorUser, "IN_PROGRESS");

        Consultation consultation = new Consultation();
        consultation.setAppointment(appointment);
        consultation.setStartedAt(OffsetDateTime.parse("2026-12-12T18:05:00+05:30"));

        ChatMessage doctorGreeting = new ChatMessage();
        setId(doctorGreeting, 801L);
        doctorGreeting.setAppointment(appointment);
        doctorGreeting.setSender(doctorUser);
        doctorGreeting.setMessageCiphertext(encryptionService.encrypt("Good evening, how are you feeling?"));
        doctorGreeting.setSentAt(OffsetDateTime.parse("2026-12-12T18:06:00+05:30"));

        ChatMessage patientReply = new ChatMessage();
        setId(patientReply, 802L);
        patientReply.setAppointment(appointment);
        patientReply.setSender(patientUser);
        patientReply.setMessageCiphertext(encryptionService.encrypt("Mild headache since morning."));
        patientReply.setSentAt(OffsetDateTime.parse("2026-12-12T18:07:00+05:30"));

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(userRepository.findById(77L)).thenReturn(Optional.of(doctorUser));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(appointment));
        when(consultationRepository.findByAppointmentId(501L)).thenReturn(Optional.of(consultation));
        when(chatMessageRepository.findByAppointmentIdOrderBySentAtAsc(501L))
                .thenReturn(List.of(doctorGreeting, patientReply));

        CustomerConsultationRoomResponse room = service.getCustomerConsultationRoom(42L, 501L);
        assertEquals("OPEN", room.roomStatus());
        assertTrue(room.canJoin());
        assertTrue(room.canSendMessages());
        assertEquals(2, room.messages().size());
        assertEquals("Dr. Synthetic Specialist", room.messages().get(0).senderLabel());
        assertFalse(room.messages().get(0).fromCurrentUser());
        assertEquals("Good evening, how are you feeling?", room.messages().get(0).content());
        assertEquals("You", room.messages().get(1).senderLabel());
        assertTrue(room.messages().get(1).fromCurrentUser());

        String plaintext = "Blood pressure was 120/80 today.";
        ConsultationChatMessageResponse sent1 =
                service.sendConsultationMessage(42L, "CUSTOMER", 501L, "  " + plaintext + "  ");
        ConsultationChatMessageResponse sent2 =
                service.sendConsultationMessage(77L, "DOCTOR", 501L, plaintext);

        assertEquals(901L, sent1.messageId());
        assertEquals("CUSTOMER", sent1.senderRole());
        assertEquals("You", sent1.senderLabel());
        assertEquals(plaintext, sent1.content());
        assertEquals("DOCTOR", sent2.senderRole());

        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(chatMessageRepository, org.mockito.Mockito.times(2)).saveAndFlush(captor.capture());
        String cipher1 = captor.getAllValues().get(0).getMessageCiphertext();
        String cipher2 = captor.getAllValues().get(1).getMessageCiphertext();

        assertTrue(cipher1.startsWith("v1:"));
        assertTrue(cipher2.startsWith("v1:"));
        assertFalse(cipher1.contains(plaintext));
        assertNotEquals(cipher1, cipher2); // fresh random GCM nonce per message
        assertEquals(plaintext, encryptionService.decrypt(cipher1));
        assertEquals(plaintext, encryptionService.decrypt(cipher2));
    }

    @Test
    void enforcesExactOneThousandCharacterLimitOnChatMessages() throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User doctorUser = createUser(77L, "DOCTOR", true);
        Appointment appointment = createOnlineAppointment(501L, patientUser, doctorUser, "IN_PROGRESS");

        Consultation consultation = new Consultation();
        consultation.setAppointment(appointment);
        consultation.setStartedAt(OffsetDateTime.parse("2026-12-12T18:05:00+05:30"));

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(appointment));
        when(consultationRepository.findByAppointmentId(501L)).thenReturn(Optional.of(consultation));

        String exactMax = "a".repeat(1000);
        ConsultationChatMessageResponse accepted =
                service.sendConsultationMessage(42L, "CUSTOMER", 501L, exactMax);
        assertEquals(1000, accepted.content().length());

        String tooLong = "a".repeat(1001);
        assertThrows(
                ConsultationRoomService.InvalidChatMessageException.class,
                () -> service.sendConsultationMessage(42L, "CUSTOMER", 501L, tooLong));
        assertThrows(
                ConsultationRoomService.InvalidChatMessageException.class,
                () -> service.sendConsultationMessage(42L, "CUSTOMER", 501L, "   "));
        assertThrows(
                ConsultationRoomService.InvalidChatMessageException.class,
                () -> service.sendConsultationMessage(42L, "CUSTOMER", 501L, null));
    }

    @Test
    void endedConsultationRemainsReadOnlyForHistoryAndRejectsNewMessages() throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User doctorUser = createUser(77L, "DOCTOR", true);
        Appointment appointment = createOnlineAppointment(501L, patientUser, doctorUser, "COMPLETED");

        Consultation consultation = new Consultation();
        consultation.setAppointment(appointment);
        consultation.setStartedAt(OffsetDateTime.parse("2026-12-12T18:05:00+05:30"));
        consultation.setEndedAt(OffsetDateTime.parse("2026-12-12T18:20:00+05:30"));

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(appointment));
        when(consultationRepository.findByAppointmentId(501L)).thenReturn(Optional.of(consultation));
        when(chatMessageRepository.findByAppointmentIdOrderBySentAtAsc(501L)).thenReturn(List.of());

        CustomerConsultationRoomResponse room = service.getCustomerConsultationRoom(42L, 501L);
        assertEquals("ENDED", room.roomStatus());
        assertTrue(room.canJoin());
        assertFalse(room.canSendMessages());

        service.authorizeStompSubscribe(42L, "CUSTOMER", 501L);

        assertThrows(
                ConsultationRoomService.ConsultationEndedException.class,
                () -> service.sendConsultationMessage(42L, "CUSTOMER", 501L, "One more question"));
        assertThrows(
                ConsultationRoomService.ConsultationEndedException.class,
                () -> service.authorizeStompSend(42L, "CUSTOMER", 501L));
        verify(chatMessageRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MANAGER", "ADMIN"})
    void deniesManagerAndAdminAccessToPrivateConsultation(String forbiddenRole) throws Exception {
        User staffUser = createUser(99L, forbiddenRole, true);
        when(userRepository.findById(99L)).thenReturn(Optional.of(staffUser));

        assertThrows(
                AccessDeniedException.class,
                () -> service.sendConsultationMessage(99L, forbiddenRole, 501L, "Inspecting"));
        assertThrows(
                AccessDeniedException.class,
                () -> service.authorizeStompSubscribe(99L, forbiddenRole, 501L));
        assertThrows(
                AccessDeniedException.class,
                () -> service.authorizeStompSend(99L, forbiddenRole, 501L));
        verify(appointmentRepository, never()).findConsultationParticipantsByAppointmentId(any());
    }

    @Test
    void deniesWrongCustomerWrongDoctorInactiveUserAndPhysicalSessions() throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User otherPatient = createUser(43L, "CUSTOMER", true);
        User inactivePatient = createUser(44L, "CUSTOMER", false);
        User doctorUser = createUser(77L, "DOCTOR", true);
        User otherDoctor = createUser(78L, "DOCTOR", true);

        Appointment onlineAppointment = createOnlineAppointment(501L, patientUser, doctorUser, "IN_PROGRESS");
        Appointment physicalAppointment = createOnlineAppointment(502L, patientUser, doctorUser, "BOOKED");
        physicalAppointment.getSession().setSessionType("PHYSICAL");

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(userRepository.findById(43L)).thenReturn(Optional.of(otherPatient));
        when(userRepository.findById(44L)).thenReturn(Optional.of(inactivePatient));
        when(userRepository.findById(78L)).thenReturn(Optional.of(otherDoctor));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(onlineAppointment));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(502L))
                .thenReturn(Optional.of(physicalAppointment));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(999L))
                .thenReturn(Optional.empty());

        assertThrows(
                AccessDeniedException.class,
                () -> service.getCustomerConsultationRoom(43L, 501L));
        assertThrows(
                AccessDeniedException.class,
                () -> service.authorizeStompSubscribe(78L, "DOCTOR", 501L));
        assertThrows(
                AccessDeniedException.class,
                () -> service.getCustomerConsultationRoom(44L, 501L));
        assertThrows(
                ConsultationRoomService.OnlineConsultationNotApplicableException.class,
                () -> service.getCustomerConsultationRoom(42L, 502L));
        assertThrows(
                ConsultationRoomService.AppointmentNotFoundException.class,
                () -> service.getCustomerConsultationRoom(42L, 999L));
        assertThrows(
                ConsultationRoomService.AppointmentNotFoundException.class,
                () -> service.getCustomerConsultationRoom(42L, 0L));
    }

    @Test
    void sensitiveCiphertextAndSenderGettersAreAnnotatedWithJsonIgnore() throws Exception {
        assertNotNull(Consultation.class.getMethod("getDiagnosisCiphertext").getAnnotation(JsonIgnore.class));
        assertNotNull(Consultation.class.getMethod("getAdviceCiphertext").getAnnotation(JsonIgnore.class));
        assertNotNull(Consultation.class.getMethod("getPrescriptionCiphertext").getAnnotation(JsonIgnore.class));
        assertNotNull(ChatMessage.class.getMethod("getSender").getAnnotation(JsonIgnore.class));
        assertNotNull(ChatMessage.class.getMethod("getMessageCiphertext").getAnnotation(JsonIgnore.class));
    }

    private static User createUser(Long id, String role, boolean active) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole(role);
        user.setActive(active);
        return user;
    }

    private static Appointment createOnlineAppointment(
            Long appointmentId,
            User patientUser,
            User doctorUser,
            String status) throws Exception {
        Specialisation specialisation = new Specialisation();
        specialisation.setName("Cardiology");

        Doctor doctor = new Doctor();
        setId(doctor, 10L);
        doctor.setUser(doctorUser);
        doctor.setDisplayName("Dr. Synthetic Specialist");
        doctor.setSpecialisation(specialisation);

        Session session = new Session();
        setId(session, 20L);
        session.setDoctor(doctor);
        session.setSessionDate(LocalDate.of(2026, 12, 12));
        session.setStartTime(LocalTime.of(18, 0));
        session.setEndTime(LocalTime.of(20, 0));
        session.setSessionType("ONLINE");

        Patient patient = new Patient();
        setId(patient, 30L);
        patient.setUser(patientUser);

        Appointment appointment = new Appointment();
        setId(appointment, appointmentId);
        appointment.setPatient(patient);
        appointment.setSession(session);
        appointment.setBookingReference("MC-20261212-20-01-SYNTH");
        appointment.setStatus(status);
        return appointment;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
