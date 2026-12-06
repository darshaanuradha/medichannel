package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.dto.CustomerAppointmentDetailResponse;
import com.medichannel.backend.dto.CustomerAppointmentPageResponse;
import com.medichannel.backend.dto.CustomerAppointmentSummaryResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class CustomerAppointmentQueryServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final String ENCRYPTION_KEY =
            Base64.getEncoder().encodeToString(new byte[32]);

    private UserRepository userRepository;
    private AppointmentRepository appointmentRepository;
    private PersonalDataEncryptionService personalDataEncryptionService;
    private CustomerAppointmentQueryService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        appointmentRepository = mock(AppointmentRepository.class);
        EmailEncryptionService emailEncryptionService =
                new EmailEncryptionService(new EmailEncryptionProperties(ENCRYPTION_KEY));
        personalDataEncryptionService = new PersonalDataEncryptionService(emailEncryptionService);
        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 12, 10, 10, 30, 0, 0, COLOMBO).toInstant(),
                COLOMBO);
        service = new CustomerAppointmentQueryService(
                userRepository,
                appointmentRepository,
                personalDataEncryptionService,
                fixedClock);
    }

    @Test
    void separatesUpcomingAndPastAppointmentsWithPaginationAndSummaryCounts() throws Exception {
        User user = createCustomerUser(42L, true);
        Patient patient = createPatient(100L, user);
        Room room = createRoom(1L, "C-204", "2nd Floor");

        Session runningSession = createSession(
                20L, 10L, "Dr. Nimal Perera", "Cardiology", "PHYSICAL", room,
                LocalDate.of(2026, 12, 10), LocalTime.of(10, 0), LocalTime.of(12, 0),
                10, 15, 2, "IN_PROGRESS");
        Session futureOnline = createSession(
                21L, 11L, "Dr. Kavindi Silva", "Dermatology", "ONLINE", null,
                LocalDate.of(2026, 12, 12), LocalTime.of(18, 0), LocalTime.of(20, 0),
                12, 0, 0, "OPEN");
        Session completedSession = createSession(
                22L, 10L, "Dr. Nimal Perera", "Cardiology", "PHYSICAL", room,
                LocalDate.of(2026, 12, 1), LocalTime.of(9, 0), LocalTime.of(11, 0),
                10, 0, 5, "COMPLETED");

        Appointment runningAppt = createAppointment(
                501L, patient, runningSession, 5, "BOOKED", "PAID", "Checkup");
        Appointment futureAppt = createAppointment(
                502L, patient, futureOnline, 3, "BOOKED", "PENDING", "Skin review");
        Appointment pastCompleted = createAppointment(
                503L, patient, completedSession, 2, "COMPLETED", "PAID", "Prior visit");
        Appointment pastCancelled = createAppointment(
                504L, patient, futureOnline, 1, "CANCELLED", "PENDING", "Cancelled visit");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(appointmentRepository.findAllDetailedByPatientUserId(42L))
                .thenReturn(List.of(runningAppt, futureAppt, pastCompleted, pastCancelled));
        when(appointmentRepository.countWaitingPatientsBetween(
                eq(20L), eq(Set.of("BOOKED", "ARRIVED")), eq(2), eq(5)))
                .thenReturn(1L);
        when(appointmentRepository.countWaitingPatientsBetween(
                eq(21L), eq(Set.of("BOOKED", "ARRIVED")), eq(0), eq(3)))
                .thenReturn(1L);

        CustomerAppointmentPageResponse upcoming = service.listMyAppointments(42L, "upcoming", 0, 1);

        assertEquals("upcoming", upcoming.view());
        assertEquals(4, upcoming.totalAppointmentsCount());
        assertEquals(2, upcoming.upcomingCount());
        assertEquals(1, upcoming.completedCount());
        assertEquals(2, upcoming.distinctDoctorsCount());
        assertEquals(2, upcoming.totalItems());
        assertEquals(2, upcoming.totalPages());
        assertTrue(upcoming.hasNext());
        assertFalse(upcoming.hasPrevious());

        CustomerAppointmentSummaryResponse first = upcoming.items().getFirst();
        assertEquals(501L, first.appointmentId());
        assertEquals(2, first.nowServingNumber());
        assertEquals(1, first.patientsAhead());
        assertEquals("C-204", first.roomNumber());
        // 10:00 + (5 - 1) * 10 + 15 delay = 10:55
        assertEquals(LocalTime.of(10, 55), first.estimatedTime());

        CustomerAppointmentPageResponse past = service.listMyAppointments(42L, "past", 0, 10);
        assertEquals(2, past.totalItems());
        assertTrue(past.items().stream().allMatch(item -> item.patientsAhead() == null));
    }

    @Test
    void returnsZeroAheadWhenCustomerIsInConsultationAndDecryptsOwnReasonInDetail() throws Exception {
        User user = createCustomerUser(42L, true);
        Patient patient = createPatient(100L, user);
        Session runningOnline = createSession(
                30L, 11L, "Dr. Kavindi Silva", "Dermatology", "ONLINE", null,
                LocalDate.of(2026, 12, 10), LocalTime.of(10, 0), LocalTime.of(12, 0),
                10, 0, 3, "IN_PROGRESS");
        Appointment inConsultation = createAppointment(
                601L, patient, runningOnline, 3, "IN_CONSULTATION", "PAID",
                "Synthetic private skin symptom");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(appointmentRepository.findDetailedByIdAndPatientUserId(601L, 42L))
                .thenReturn(Optional.of(inConsultation));

        CustomerAppointmentDetailResponse detail = service.getMyAppointmentDetail(42L, 601L);

        assertEquals(601L, detail.appointmentId());
        assertEquals(3, detail.nowServingNumber());
        assertEquals(0, detail.patientsAhead());
        assertNull(detail.roomNumber());
        assertEquals("Synthetic private skin symptom", detail.reason());
    }

    @Test
    void deniesWrongOwnerInactiveAccountAndInvalidQueryParameters() throws Exception {
        User activeCustomer = createCustomerUser(42L, true);
        User inactiveCustomer = createCustomerUser(43L, false);
        when(userRepository.findById(42L)).thenReturn(Optional.of(activeCustomer));
        when(userRepository.findById(43L)).thenReturn(Optional.of(inactiveCustomer));
        when(appointmentRepository.findDetailedByIdAndPatientUserId(999L, 42L))
                .thenReturn(Optional.empty());

        assertThrows(
                CustomerAppointmentQueryService.AppointmentNotFoundException.class,
                () -> service.getMyAppointmentDetail(42L, 999L));
        assertThrows(
                AccessDeniedException.class,
                () -> service.listMyAppointments(43L, "upcoming", 0, 10));
        assertThrows(
                CustomerAppointmentQueryService.InvalidAppointmentViewException.class,
                () -> service.listMyAppointments(42L, "invalid", 0, 10));
        assertThrows(
                CustomerAppointmentQueryService.InvalidAppointmentViewException.class,
                () -> service.listMyAppointments(42L, "upcoming", -1, 10));
        assertThrows(
                CustomerAppointmentQueryService.InvalidAppointmentViewException.class,
                () -> service.listMyAppointments(42L, "upcoming", 0, 51));
    }

    @Test
    void returnsEmptyPageWhenCustomerHasNoAppointments() throws Exception {
        User user = createCustomerUser(42L, true);
        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(appointmentRepository.findAllDetailedByPatientUserId(42L)).thenReturn(List.of());
        when(appointmentRepository.countWaitingPatientsBetween(any(), any(), anyInt(), anyInt()))
                .thenReturn(0L);

        CustomerAppointmentPageResponse response = service.listMyAppointments(42L, null, null, null);

        assertEquals("upcoming", response.view());
        assertEquals(0, response.totalItems());
        assertEquals(0, response.totalAppointmentsCount());
        assertTrue(response.items().isEmpty());
    }

    private User createCustomerUser(Long id, boolean active) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole("CUSTOMER");
        user.setActive(active);
        return user;
    }

    private Patient createPatient(Long id, User user) throws Exception {
        Patient patient = new Patient();
        setId(patient, id);
        patient.setUser(user);
        return patient;
    }

    private Room createRoom(Long id, String number, String location) throws Exception {
        Room room = new Room();
        setId(room, id);
        room.setRoomNumber(number);
        room.setLocation(location);
        room.setActive(true);
        return room;
    }

    private Session createSession(
            Long id,
            Long doctorId,
            String doctorName,
            String specName,
            String type,
            Room room,
            LocalDate date,
            LocalTime start,
            LocalTime end,
            int minutesPerPatient,
            int delayMinutes,
            int currentAppointmentNumber,
            String status) throws Exception {
        Specialisation spec = new Specialisation();
        setId(spec, 1L);
        spec.setName(specName);
        spec.setActive(true);

        Doctor doctor = new Doctor();
        setId(doctor, doctorId);
        doctor.setDisplayName(doctorName);
        doctor.setSlmcNumber("SLMC-" + doctorId);
        doctor.setQualifications("MBBS, MD");
        doctor.setSpecialisation(spec);
        doctor.setConsultationFee(new BigDecimal("4000.00"));
        doctor.setActive(true);

        Session session = new Session();
        setId(session, id);
        session.setDoctor(doctor);
        session.setRoom(room);
        session.setSessionDate(date);
        session.setStartTime(start);
        session.setEndTime(end);
        session.setSessionType(type);
        session.setMaxPatients(20);
        session.setMinutesPerPatient(minutesPerPatient);
        session.setFee(new BigDecimal("4000.00"));
        session.setDelayMinutes(delayMinutes);
        session.setNextAppointmentNumber(10);
        session.setCurrentAppointmentNumber(currentAppointmentNumber);
        session.setStatus(status);
        return session;
    }

    private Appointment createAppointment(
            Long id,
            Patient patient,
            Session session,
            int number,
            String status,
            String paymentStatus,
            String reason) throws Exception {
        Appointment appointment = new Appointment();
        setId(appointment, id);
        appointment.setPatient(patient);
        appointment.setSession(session);
        appointment.setAppointmentNumber(number);
        appointment.setBookingReference("MC-REF-" + id);
        appointment.setReasonCiphertext(personalDataEncryptionService.encrypt(reason));
        appointment.setStatus(status);
        appointment.setPaymentStatus(paymentStatus);
        appointment.setBookedAt(OffsetDateTime.parse("2026-12-09T09:00:00+05:30"));
        return appointment;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
