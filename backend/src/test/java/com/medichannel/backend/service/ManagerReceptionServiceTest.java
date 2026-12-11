package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.AppointmentResponse;
import com.medichannel.backend.dto.BookAppointmentRequest;
import com.medichannel.backend.dto.CreateWalkInAppointmentRequest;
import com.medichannel.backend.dto.ManagerReceptionAppointmentResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.RecordManagerPaymentRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Payment;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ManagerReceptionServiceTest {

    // 20:00Z on Dec 10 is 01:30+05:30 on Dec 11 in Asia/Colombo.
    private static final Clock COLOMBO_NEXT_DAY_CLOCK =
            Clock.fixed(Instant.parse("2026-12-10T20:00:00Z"), ZoneOffset.UTC);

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
    private PatientRepository patientRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private PersonalDataEncryptionService personalDataEncryptionService;

    @Mock
    private AppointmentService appointmentService;

    private ManagerReceptionService service;
    private Session session;
    private Doctor doctor;
    private Specialisation specialisation;
    private Room room;
    private Patient patient;
    private Appointment appointment;

    @BeforeEach
    void setUp() {
        service = new ManagerReceptionService(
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
                COLOMBO_NEXT_DAY_CLOCK);

        specialisation = new Specialisation();
        ReflectionTestUtils.setField(specialisation, "id", 2L);
        specialisation.setName("Cardiology");

        doctor = new Doctor();
        ReflectionTestUtils.setField(doctor, "id", 12L);
        doctor.setSpecialisationId(2L);
        doctor.setDisplayName("Dr Kavinda");

        room = new Room();
        ReflectionTestUtils.setField(room, "id", 3L);
        room.setRoomNumber("R-101");

        session = new Session();
        ReflectionTestUtils.setField(session, "id", 55L);
        session.setDoctorId(12L);
        session.setRoomId(3L);
        session.setSessionDate(LocalDate.of(2026, 12, 11));
        session.setStartTime(LocalTime.of(9, 0));
        session.setEndTime(LocalTime.of(12, 0));
        session.setSessionType("PHYSICAL");
        session.setMinutesPerPatient(15);
        session.setMaxPatients(20);
        session.setFee(new BigDecimal("3500.00"));
        session.setDelayMinutes(10);
        session.setStatus("SCHEDULED");

        patient = new Patient();
        patient.setId(81L);
        patient.setUserId(401L);
        patient.setFullNameCiphertext("enc:Nimal Perera");
        patient.setPhoneCiphertext("enc:0771234567");
        patient.setNicCiphertext("enc:912345678V");

        appointment = new Appointment();
        appointment.setId(201L);
        appointment.setPatientId(81L);
        appointment.setSessionId(55L);
        appointment.setAppointmentNumber(2);
        appointment.setBookingReference("ref-201");
        appointment.setReasonCiphertext("enc:Private chest pain note");
        appointment.setStatus("BOOKED");
        appointment.setPaymentStatus("pending");
    }

    @Test
    void listUsesColomboTodayByDefaultMasksPhoneAndOmitsClinicalData() {
        LocalDate colomboToday = LocalDate.of(2026, 12, 11);
        when(appointmentRepository.findManagerAppointments(
                true, colomboToday, false, 0L, false, "", false, 0, PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(appointment)));
        when(sessionRepository.findAllById(Set.of(55L))).thenReturn(List.of(session));
        when(doctorRepository.findAllById(Set.of(12L))).thenReturn(List.of(doctor));
        when(specialisationRepository.findAllById(Set.of(2L))).thenReturn(List.of(specialisation));
        when(roomRepository.findAllById(Set.of(3L))).thenReturn(List.of(room));
        when(patientRepository.findAllById(Set.of(81L))).thenReturn(List.of(patient));
        when(paymentRepository.findByAppointmentIdIn(Set.of(201L))).thenReturn(List.of());
        when(personalDataEncryptionService.decrypt("enc:Nimal Perera")).thenReturn("Nimal Perera");
        when(personalDataEncryptionService.decrypt("enc:0771234567")).thenReturn("0771234567");

        PageResponse<ManagerReceptionAppointmentResponse> page =
                service.list(0, 20, null, null, null, null);

        assertEquals(1, page.content().size());
        ManagerReceptionAppointmentResponse item = page.content().get(0);
        assertEquals(201L, item.appointmentId());
        assertEquals("Nimal Perera", item.patientName());
        assertEquals("******4567", item.patientPhone());
        assertFalse(item.toString().contains("Private chest pain note"));
        assertFalse(item.toString().contains("912345678V"));
        assertFalse(item.toString().contains("0771234567"));
        // 09:00 + 10 min delay + (2 - 1) * 15 min = 09:25+05:30
        assertEquals(
                OffsetDateTime.of(2026, 12, 11, 9, 25, 0, 0, ZoneOffset.ofHoursMinutes(5, 30)),
                item.estimatedTime());
    }

    @Test
    void markArrivedTransitionsBookedToArrivedAndRejectsInvalidStates() {
        when(appointmentRepository.findByIdForUpdate(201L)).thenReturn(Optional.of(appointment));
        when(sessionRepository.findById(55L)).thenReturn(Optional.of(session));
        when(appointmentRepository.saveAndFlush(appointment)).thenReturn(appointment);
        when(paymentRepository.findByAppointmentId(201L)).thenReturn(Optional.empty());
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(doctor));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(specialisation));
        when(roomRepository.findById(3L)).thenReturn(Optional.of(room));
        when(patientRepository.findById(81L)).thenReturn(Optional.of(patient));
        when(personalDataEncryptionService.decrypt("enc:Nimal Perera")).thenReturn("Nimal Perera");
        when(personalDataEncryptionService.decrypt("enc:0771234567")).thenReturn("0771234567");

        ManagerReceptionAppointmentResponse arrived = service.markArrived(201L, 99L, "127.0.0.1");
        assertEquals("ARRIVED", arrived.status());

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        assertEquals("APPOINTMENT_ARRIVED", auditCaptor.getValue().getAction());
        assertEquals("APPOINTMENT", auditCaptor.getValue().getEntityType());
        assertEquals(201L, auditCaptor.getValue().getEntityId());

        assertThrows(ResourceConflictException.class, () -> service.markArrived(201L, 99L, null));

        appointment.setStatus("COMPLETED");
        assertThrows(ResourceConflictException.class, () -> service.markArrived(201L, 99L, null));

        appointment.setStatus("CANCELLED");
        assertThrows(ResourceConflictException.class, () -> service.markArrived(201L, 99L, null));

        // BR-08: online sessions skip ARRIVED
        appointment.setStatus("BOOKED");
        session.setSessionType("ONLINE");
        assertThrows(ResourceConflictException.class, () -> service.markArrived(201L, 99L, null));
    }

    @Test
    void recordPaymentValidatesFeePreventsDuplicatesAndPersistsAuditLog() {
        when(appointmentRepository.findByIdForUpdate(201L)).thenReturn(Optional.of(appointment));
        when(paymentRepository.existsByAppointmentId(201L)).thenReturn(false);
        when(sessionRepository.findById(55L)).thenReturn(Optional.of(session));

        InvalidRequestException mismatched = assertThrows(
                InvalidRequestException.class,
                () -> service.recordPayment(
                        201L,
                        new RecordManagerPaymentRequest(new BigDecimal("3000.00"), "CASH"),
                        99L,
                        "127.0.0.1"));
        assertNotNull(mismatched.getFieldErrors().get("amount"));

        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> {
            Payment saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 701L);
            return saved;
        });
        when(appointmentRepository.saveAndFlush(appointment)).thenReturn(appointment);
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(doctor));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(specialisation));
        when(roomRepository.findById(3L)).thenReturn(Optional.of(room));
        when(patientRepository.findById(81L)).thenReturn(Optional.of(patient));
        when(personalDataEncryptionService.decrypt("enc:Nimal Perera")).thenReturn("Nimal Perera");
        when(personalDataEncryptionService.decrypt("enc:0771234567")).thenReturn("0771234567");

        ManagerReceptionAppointmentResponse paid = service.recordPayment(
                201L,
                new RecordManagerPaymentRequest(new BigDecimal("3500.00"), "card"),
                99L,
                "127.0.0.1");

        assertEquals("paid", paid.paymentStatus());
        assertEquals("CARD", paid.paymentMethod());
        assertEquals(new BigDecimal("3500.00"), paid.amount());

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        assertEquals("PAYMENT_RECORDED", auditCaptor.getValue().getAction());
        assertEquals("PAYMENT", auditCaptor.getValue().getEntityType());
        assertEquals(701L, auditCaptor.getValue().getEntityId());

        assertThrows(
                ResourceConflictException.class,
                () -> service.recordPayment(
                        201L,
                        new RecordManagerPaymentRequest(new BigDecimal("3500.00"), "CASH"),
                        99L,
                        null));
    }

    @Test
    void createWalkInDelegatesToAppointmentServiceAndRecordsAuditLog() {
        AppointmentResponse bookedResponse = new AppointmentResponse(
                305L,
                55L,
                "ref-305",
                4,
                "BOOKED",
                "pending",
                OffsetDateTime.now(ZoneOffset.UTC),
                OffsetDateTime.now(ZoneOffset.UTC),
                LocalDate.of(2026, 12, 11),
                LocalTime.of(9, 0),
                LocalTime.of(12, 0),
                "PHYSICAL",
                "SCHEDULED",
                new BigDecimal("3500.00"),
                12L,
                "Dr Kavinda",
                "Cardiology",
                3L,
                "R-101",
                "Ground",
                "Fever check",
                null,
                null);
        Appointment walkIn = new Appointment();
        walkIn.setId(305L);
        walkIn.setPatientId(81L);
        walkIn.setSessionId(55L);
        walkIn.setAppointmentNumber(4);
        walkIn.setStatus("BOOKED");
        walkIn.setPaymentStatus("pending");

        when(appointmentService.bookWalkIn(401L, new BookAppointmentRequest(55L, "Fever check")))
                .thenReturn(bookedResponse);
        when(appointmentRepository.findById(305L)).thenReturn(Optional.of(walkIn));
        when(sessionRepository.findById(55L)).thenReturn(Optional.of(session));
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(doctor));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(specialisation));
        when(roomRepository.findById(3L)).thenReturn(Optional.of(room));
        when(patientRepository.findById(81L)).thenReturn(Optional.of(patient));
        when(personalDataEncryptionService.decrypt("enc:Nimal Perera")).thenReturn("Nimal Perera");
        when(personalDataEncryptionService.decrypt("enc:0771234567")).thenReturn("0771234567");

        ManagerReceptionAppointmentResponse result = service.createWalkIn(
                new CreateWalkInAppointmentRequest(55L, 401L, "Fever check"),
                99L,
                "127.0.0.1");

        assertEquals(305L, result.appointmentId());
        assertEquals(4, result.appointmentNumber());
        assertEquals("******4567", result.patientPhone());

        verify(appointmentService).bookWalkIn(eq(401L), eq(new BookAppointmentRequest(55L, "Fever check")));

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        assertEquals("WALK_IN_APPOINTMENT_CREATED", auditCaptor.getValue().getAction());
        assertEquals("APPOINTMENT", auditCaptor.getValue().getEntityType());
        assertEquals(305L, auditCaptor.getValue().getEntityId());
    }
}
