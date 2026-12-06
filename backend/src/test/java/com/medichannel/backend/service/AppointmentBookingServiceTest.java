package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.dto.AppointmentBookingRequest;
import com.medichannel.backend.dto.AppointmentBookingResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.event.SessionAvailabilityChangedEvent;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

class AppointmentBookingServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final String ENCRYPTION_KEY =
            Base64.getEncoder().encodeToString(new byte[32]);

    private UserRepository userRepository;
    private PatientRepository patientRepository;
    private SessionRepository sessionRepository;
    private AppointmentRepository appointmentRepository;
    private PersonalDataEncryptionService personalDataEncryptionService;
    private ApplicationEventPublisher eventPublisher;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        patientRepository = mock(PatientRepository.class);
        sessionRepository = mock(SessionRepository.class);
        appointmentRepository = mock(AppointmentRepository.class);
        EmailEncryptionService emailEncryptionService =
                new EmailEncryptionService(new EmailEncryptionProperties(ENCRYPTION_KEY));
        personalDataEncryptionService = new PersonalDataEncryptionService(emailEncryptionService);
        eventPublisher = mock(ApplicationEventPublisher.class);

        when(sessionRepository.saveAndFlush(any(Session.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenAnswer(invocation -> {
                    Appointment a = invocation.getArgument(0);
                    setId(a, 501L);
                    return a;
                });
    }

    @Test
    void booksPhysicalAppointmentAllocatesNumberEncryptsReasonAndAppliesEstimateFormulaWithDelay()
            throws Exception {
        AppointmentBookingService service = serviceAt(2026, 12, 10, 8, 59, 59);
        User user = createCustomerUser(42L, true);
        Patient patient = createPatient(100L, user);
        Room room = createRoom(10L, "C-204", "2nd Floor, Cardiac Centre", true);
        Session session = createSession(
                20L, "PHYSICAL", room, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                15, 10, 15, 4, "OPEN");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(session));
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                100L, 20L, AppointmentBookingService.ACTIVE_APPOINTMENT_STATUSES))
                .thenReturn(false);

        AppointmentBookingResponse response = service.bookAppointment(
                42L,
                new AppointmentBookingRequest(20L, "Synthetic chest checkup follow-up"));

        assertEquals(501L, response.appointmentId());
        assertEquals(4, response.appointmentNumber());
        assertEquals(5, session.getNextAppointmentNumber());
        assertEquals("PHYSICAL", response.sessionType());
        assertEquals("C-204", response.roomNumber());
        assertEquals("2nd Floor, Cardiac Centre", response.roomLocation());
        // BR-06: 10:00 + (4 - 1) * 10 min + 15 min delay = 10:45
        assertEquals(LocalTime.of(10, 45), response.estimatedTime());
        assertEquals("BOOKED", response.status());
        assertEquals("PENDING", response.paymentStatus());
        assertTrue(response.bookingReference().startsWith("MC-20261210-20-04-"));

        ArgumentCaptor<Appointment> savedCaptor = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentRepository).saveAndFlush(savedCaptor.capture());
        String ciphertext = savedCaptor.getValue().getReasonCiphertext();
        assertTrue(ciphertext.startsWith("v1:"));
        assertNotEquals("Synthetic chest checkup follow-up", ciphertext);
        assertEquals(
                "Synthetic chest checkup follow-up",
                personalDataEncryptionService.decrypt(ciphertext));

        ArgumentCaptor<SessionAvailabilityChangedEvent> eventCaptor =
                ArgumentCaptor.forClass(SessionAvailabilityChangedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(20L, eventCaptor.getValue().sessionId());
        assertEquals(11, eventCaptor.getValue().numbersRemaining());
        assertEquals(15, eventCaptor.getValue().maxPatients());
    }

    @Test
    void booksOnlineAppointmentWithoutRoomAndComputesEstimateWithoutDelay() throws Exception {
        AppointmentBookingService service = serviceAt(2026, 12, 10, 9, 29, 59);
        User user = createCustomerUser(42L, true);
        Patient patient = createPatient(100L, user);
        Session session = createSession(
                21L, "ONLINE", null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                12, 12, 0, 1, "SCHEDULED");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(21L)).thenReturn(Optional.of(session));
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                100L, 21L, AppointmentBookingService.ACTIVE_APPOINTMENT_STATUSES))
                .thenReturn(false);

        AppointmentBookingResponse response = service.bookAppointment(
                42L,
                new AppointmentBookingRequest(21L, "Synthetic online review"));

        assertEquals(1, response.appointmentNumber());
        assertEquals(2, session.getNextAppointmentNumber());
        assertEquals("ONLINE", response.sessionType());
        assertNull(response.roomNumber());
        assertNull(response.roomLocation());
        // BR-06: 10:00 + (1 - 1) * 12 + 0 = 10:00
        assertEquals(LocalTime.of(10, 0), response.estimatedTime());
    }

    @Test
    void enforcesExactAsiaColomboCutoffBoundariesForPhysicalAndOnlineSessions() throws Exception {
        User user = createCustomerUser(42L, true);
        Patient patient = createPatient(100L, user);
        Room room = createRoom(10L, "C-101", "Ground", true);
        Session physical = createSession(
                20L, "PHYSICAL", room, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                10, 10, 0, 1, "OPEN");
        Session online = createSession(
                21L, "ONLINE", null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                10, 10, 0, 1, "OPEN");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(physical));
        when(sessionRepository.findByIdForUpdate(21L)).thenReturn(Optional.of(online));

        // Exact 09:00:00+05:30 -> PHYSICAL cutoff reached -> closed; ONLINE still open
        AppointmentBookingService atPhysicalCutoff = serviceAt(2026, 12, 10, 9, 0, 0);
        assertThrows(
                AppointmentBookingService.BookingClosedException.class,
                () -> atPhysicalCutoff.bookAppointment(42L, new AppointmentBookingRequest(20L, "Checkup")));

        // Exact 09:30:00+05:30 -> ONLINE cutoff reached -> closed
        AppointmentBookingService atOnlineCutoff = serviceAt(2026, 12, 10, 9, 30, 0);
        assertThrows(
                AppointmentBookingService.BookingClosedException.class,
                () -> atOnlineCutoff.bookAppointment(42L, new AppointmentBookingRequest(21L, "Checkup")));

        verify(appointmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void enforcesCapacityBoundaryAndRejectsOverbookingAtLastSlot() throws Exception {
        AppointmentBookingService service = serviceAt(2026, 12, 10, 8, 0, 0);
        User user = createCustomerUser(42L, true);
        Patient patient = createPatient(100L, user);
        Session lastSlotSession = createSession(
                22L, "ONLINE", null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                5, 10, 0, 5, "OPEN");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(22L)).thenReturn(Optional.of(lastSlotSession));
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(any(), any(), any()))
                .thenReturn(false);

        // Final slot (5 of 5) succeeds
        AppointmentBookingResponse response = service.bookAppointment(
                42L, new AppointmentBookingRequest(22L, "Final slot booking"));
        assertEquals(5, response.appointmentNumber());
        assertEquals(6, lastSlotSession.getNextAppointmentNumber());

        // Subsequent request for same session fails with SessionFullException (6 > 5)
        assertThrows(
                AppointmentBookingService.SessionFullException.class,
                () -> service.bookAppointment(42L, new AppointmentBookingRequest(22L, "Overflow booking")));
    }

    @Test
    void rejectsDuplicateActiveBookingAndTranslatesConcurrentUniqueViolation() throws Exception {
        AppointmentBookingService service = serviceAt(2026, 12, 10, 8, 0, 0);
        User user = createCustomerUser(42L, true);
        Patient patient = createPatient(100L, user);
        Session session = createSession(
                23L, "ONLINE", null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                10, 10, 0, 1, "OPEN");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(23L)).thenReturn(Optional.of(session));
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(
                eq(100L), eq(23L), eq(AppointmentBookingService.ACTIVE_APPOINTMENT_STATUSES)))
                .thenReturn(true);

        assertThrows(
                AppointmentBookingService.DuplicateActiveBookingException.class,
                () -> service.bookAppointment(42L, new AppointmentBookingRequest(23L, "Duplicate")));
        verify(sessionRepository, never()).saveAndFlush(any());

        // Concurrent unique violation race on saveAndFlush -> rolls back cleanly
        when(appointmentRepository.existsByPatientIdAndSessionIdAndStatusIn(any(), any(), any()))
                .thenReturn(false);
        when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "unique constraint",
                        new SQLException("unique constraint", "23505")));

        assertThrows(
                AppointmentBookingService.DuplicateActiveBookingException.class,
                () -> service.bookAppointment(42L, new AppointmentBookingRequest(23L, "Race")));
    }

    @Test
    void rejectsInvalidCapacitySlotDurationClosedStatusAndInactiveCustomer() throws Exception {
        AppointmentBookingService service = serviceAt(2026, 12, 10, 8, 0, 0);
        User inactiveUser = createCustomerUser(42L, false);
        when(userRepository.findById(42L)).thenReturn(Optional.of(inactiveUser));
        assertThrows(
                AccessDeniedException.class,
                () -> service.bookAppointment(42L, new AppointmentBookingRequest(20L, "Reason")));

        User activeUser = createCustomerUser(43L, true);
        Patient patient = createPatient(101L, activeUser);
        Session closedSession = createSession(
                30L, "ONLINE", null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                10, 10, 0, 1, "CANCELLED");
        Session badCapacity = createSession(
                31L, "ONLINE", null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                61, 10, 0, 1, "OPEN");
        Session badSlotDuration = createSession(
                32L, "ONLINE", null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0),
                10, 4, 0, 1, "OPEN");

        when(userRepository.findById(43L)).thenReturn(Optional.of(activeUser));
        when(patientRepository.findByUserId(43L)).thenReturn(Optional.of(patient));
        when(sessionRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(closedSession));
        when(sessionRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(badCapacity));
        when(sessionRepository.findByIdForUpdate(32L)).thenReturn(Optional.of(badSlotDuration));

        assertThrows(
                AppointmentBookingService.BookingNotAllowedException.class,
                () -> service.bookAppointment(43L, new AppointmentBookingRequest(30L, "Reason")));
        assertThrows(
                AppointmentBookingService.BookingNotAllowedException.class,
                () -> service.bookAppointment(43L, new AppointmentBookingRequest(31L, "Reason")));
        assertThrows(
                AppointmentBookingService.BookingNotAllowedException.class,
                () -> service.bookAppointment(43L, new AppointmentBookingRequest(32L, "Reason")));
    }

    @Test
    void bookingIsTransactionalAndSensitiveAppointmentGettersAreJsonIgnored() throws Exception {
        Transactional tx = AppointmentBookingService.class
                .getMethod("bookAppointment", Long.class, AppointmentBookingRequest.class)
                .getAnnotation(Transactional.class);
        assertTrue(tx != null);
        assertTrue(Appointment.class.getMethod("getPatient").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Appointment.class.getMethod("getReasonCiphertext").isAnnotationPresent(JsonIgnore.class));
    }

    private AppointmentBookingService serviceAt(
            int year, int month, int day, int hour, int minute, int second) {
        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(year, month, day, hour, minute, second, 0, COLOMBO).toInstant(),
                COLOMBO);
        return new AppointmentBookingService(
                userRepository,
                patientRepository,
                sessionRepository,
                appointmentRepository,
                personalDataEncryptionService,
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

    private static Patient createPatient(Long id, User user) throws Exception {
        Patient patient = new Patient();
        setId(patient, id);
        patient.setUser(user);
        return patient;
    }

    private static Room createRoom(Long id, String number, String location, boolean active)
            throws Exception {
        Room room = new Room();
        setId(room, id);
        room.setRoomNumber(number);
        room.setLocation(location);
        room.setActive(active);
        return room;
    }

    private static Session createSession(
            Long id,
            String type,
            Room room,
            LocalDate date,
            LocalTime start,
            LocalTime end,
            int maxPatients,
            int minutesPerPatient,
            int delayMinutes,
            int nextAppointmentNumber,
            String status) throws Exception {
        Specialisation spec = new Specialisation();
        setId(spec, 1L);
        spec.setName("Cardiology");
        spec.setActive(true);

        Doctor doctor = new Doctor();
        setId(doctor, 10L);
        doctor.setDisplayName("Dr. Nimal Perera");
        doctor.setSlmcNumber("SLMC-1");
        doctor.setSpecialisation(spec);
        doctor.setConsultationFee(new BigDecimal("4500.00"));
        doctor.setActive(true);

        Session session = new Session();
        setId(session, id);
        session.setDoctor(doctor);
        session.setRoom(room);
        session.setSessionDate(date);
        session.setStartTime(start);
        session.setEndTime(end);
        session.setSessionType(type);
        session.setMaxPatients(maxPatients);
        session.setMinutesPerPatient(minutesPerPatient);
        session.setFee(new BigDecimal("4500.00"));
        session.setDelayMinutes(delayMinutes);
        session.setNextAppointmentNumber(nextAppointmentNumber);
        session.setCurrentAppointmentNumber(0);
        session.setStatus(status);
        return session;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
