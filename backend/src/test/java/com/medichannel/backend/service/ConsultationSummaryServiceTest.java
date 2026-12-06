package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.dto.CustomerConsultationSummaryResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

class ConsultationSummaryServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final String TEST_AES_KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private UserRepository userRepository;
    private AppointmentRepository appointmentRepository;
    private ConsultationRepository consultationRepository;
    private FeedbackRepository feedbackRepository;
    private AuditLogRepository auditLogRepository;
    private PersonalDataEncryptionService encryptionService;
    private ConsultationSummaryService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        appointmentRepository = mock(AppointmentRepository.class);
        consultationRepository = mock(ConsultationRepository.class);
        feedbackRepository = mock(FeedbackRepository.class);
        auditLogRepository = mock(AuditLogRepository.class);

        EmailEncryptionProperties properties = new EmailEncryptionProperties(TEST_AES_KEY);
        encryptionService = new PersonalDataEncryptionService(new EmailEncryptionService(properties));

        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 12, 12, 19, 0, 0, 0, COLOMBO).toInstant(),
                COLOMBO);
        AuditLogService auditLogService = new AuditLogService(auditLogRepository, fixedClock);
        service = new ConsultationSummaryService(
                userRepository,
                appointmentRepository,
                consultationRepository,
                feedbackRepository,
                encryptionService,
                auditLogService);

        when(auditLogRepository.saveAndFlush(any(AuditLog.class)))
                .thenAnswer(invocation -> {
                    AuditLog log = invocation.getArgument(0);
                    setId(log, 601L);
                    return log;
                });
    }

    @Test
    void ownerReadsCompletedSummaryDecryptsFieldsAndWritesAuditLogWithoutMedicalContent()
            throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User doctorUser = createUser(77L, "DOCTOR", true);
        Appointment appointment = createAppointment(501L, patientUser, doctorUser, "PHYSICAL", "COMPLETED");

        Consultation consultation = new Consultation();
        setId(consultation, 301L);
        consultation.setAppointment(appointment);
        consultation.setStartedAt(OffsetDateTime.parse("2026-12-12T18:10:00+05:30"));
        consultation.setEndedAt(OffsetDateTime.parse("2026-12-12T18:25:00+05:30"));
        consultation.setDiagnosisCiphertext(encryptionService.encrypt("Mild seasonal allergic rhinitis"));
        consultation.setAdviceCiphertext(encryptionService.encrypt("Stay hydrated and avoid dust triggers"));
        consultation.setPrescriptionCiphertext(encryptionService.encrypt("Cetirizine 10mg once nightly for 7 days"));

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(appointment));
        when(consultationRepository.findByAppointmentId(501L)).thenReturn(Optional.of(consultation));
        when(feedbackRepository.existsByAppointmentId(501L)).thenReturn(false);

        CustomerConsultationSummaryResponse response =
                service.getConsultationSummary(42L, "CUSTOMER", 501L, "127.0.0.1");

        assertEquals(501L, response.appointmentId());
        assertEquals("Synthetic Patient", response.patientFullName());
        assertEquals("Dr. Synthetic Specialist", response.doctorName());
        assertEquals("SLMC-99881", response.doctorSlmcNumber());
        assertEquals("Mild seasonal allergic rhinitis", response.diagnosis());
        assertEquals("Stay hydrated and avoid dust triggers", response.advice());
        assertEquals("Cetirizine 10mg once nightly for 7 days", response.prescription());
        assertFalse(response.hasFeedback());

        // Verify persisted ciphertext remains encrypted and never holds plaintext
        assertTrue(consultation.getDiagnosisCiphertext().startsWith("v1:"));
        assertFalse(consultation.getDiagnosisCiphertext().contains("rhinitis"));
        assertTrue(consultation.getPrescriptionCiphertext().startsWith("v1:"));
        assertFalse(consultation.getPrescriptionCiphertext().contains("Cetirizine"));

        // Verify audit record was written with ZERO medical content
        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        AuditLog audit = auditCaptor.getValue();
        assertEquals(42L, audit.getUser().getId());
        assertEquals(AuditLogService.ACTION_CONSULTATION_SUMMARY_VIEWED, audit.getAction());
        assertEquals(AuditLogService.ENTITY_CONSULTATION, audit.getEntityType());
        assertEquals(301L, audit.getEntityId());
        assertEquals("127.0.0.1", audit.getIpAddress().getHostAddress());
        assertFalse(audit.getAction().contains("Cetirizine"));
        assertFalse(audit.getEntityType().contains("rhinitis"));
    }

    @Test
    void customerCannotAccessSummaryBeforeCompletionWhileTreatingDoctorCanReadDuringConsultation()
            throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User doctorUser = createUser(77L, "DOCTOR", true);
        Appointment inProgressAppointment =
                createAppointment(501L, patientUser, doctorUser, "ONLINE", "IN_PROGRESS");

        Consultation consultation = new Consultation();
        setId(consultation, 301L);
        consultation.setAppointment(inProgressAppointment);
        consultation.setStartedAt(OffsetDateTime.parse("2026-12-12T18:10:00+05:30"));
        consultation.setDiagnosisCiphertext(encryptionService.encrypt("Preliminary notes"));

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(userRepository.findById(77L)).thenReturn(Optional.of(doctorUser));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(inProgressAppointment));
        when(consultationRepository.findByAppointmentId(501L)).thenReturn(Optional.of(consultation));
        when(feedbackRepository.existsByAppointmentId(501L)).thenReturn(false);

        // Customer denied before completion
        assertThrows(
                ConsultationSummaryService.ConsultationNotCompletedException.class,
                () -> service.getConsultationSummary(42L, "CUSTOMER", 501L, "127.0.0.1"));
        verify(auditLogRepository, never()).saveAndFlush(any());

        // Treating doctor permitted during active consultation
        CustomerConsultationSummaryResponse doctorView =
                service.getConsultationSummary(77L, "DOCTOR", 501L, "not-an-ip");
        assertEquals("Preliminary notes", doctorView.diagnosis());
        assertNull(doctorView.prescription());
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(captor.capture());
        assertEquals(77L, captor.getValue().getUser().getId());
        assertNull(captor.getValue().getIpAddress());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MANAGER", "ADMIN"})
    void deniesManagerAndAdminAccessToMedicalSummary(String forbiddenRole) throws Exception {
        User staffUser = createUser(99L, forbiddenRole, true);
        when(userRepository.findById(99L)).thenReturn(Optional.of(staffUser));

        assertThrows(
                AccessDeniedException.class,
                () -> service.getConsultationSummary(99L, forbiddenRole, 501L, "127.0.0.1"));
        verify(appointmentRepository, never()).findConsultationParticipantsByAppointmentId(any());
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void deniesWrongCustomerWrongDoctorInactiveUserAndMissingConsultation() throws Exception {
        User patientUser = createUser(42L, "CUSTOMER", true);
        User otherPatient = createUser(43L, "CUSTOMER", true);
        User inactivePatient = createUser(44L, "CUSTOMER", false);
        User doctorUser = createUser(77L, "DOCTOR", true);
        User otherDoctor = createUser(78L, "DOCTOR", true);

        Appointment completed = createAppointment(501L, patientUser, doctorUser, "ONLINE", "COMPLETED");

        when(userRepository.findById(42L)).thenReturn(Optional.of(patientUser));
        when(userRepository.findById(43L)).thenReturn(Optional.of(otherPatient));
        when(userRepository.findById(44L)).thenReturn(Optional.of(inactivePatient));
        when(userRepository.findById(78L)).thenReturn(Optional.of(otherDoctor));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(completed));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(999L))
                .thenReturn(Optional.empty());
        when(consultationRepository.findByAppointmentId(501L)).thenReturn(Optional.empty());

        assertThrows(
                AccessDeniedException.class,
                () -> service.getConsultationSummary(43L, "CUSTOMER", 501L, "127.0.0.1"));
        assertThrows(
                AccessDeniedException.class,
                () -> service.getConsultationSummary(78L, "DOCTOR", 501L, "127.0.0.1"));
        assertThrows(
                AccessDeniedException.class,
                () -> service.getConsultationSummary(44L, "CUSTOMER", 501L, "127.0.0.1"));
        assertThrows(
                ConsultationSummaryService.AppointmentNotFoundException.class,
                () -> service.getConsultationSummary(42L, "CUSTOMER", 999L, "127.0.0.1"));
        assertThrows(
                ConsultationSummaryService.ConsultationNotAvailableException.class,
                () -> service.getConsultationSummary(42L, "CUSTOMER", 501L, "127.0.0.1"));
        verify(auditLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void feedbackAndAuditEntitiesProtectLazyAssociationsWithJsonIgnore() throws Exception {
        assertNotNull(Feedback.class.getMethod("getAppointment").getAnnotation(JsonIgnore.class));
        assertNotNull(Feedback.class.getMethod("getDoctor").getAnnotation(JsonIgnore.class));
        assertNotNull(AuditLog.class.getMethod("getUser").getAnnotation(JsonIgnore.class));
    }

    private User createUser(Long id, String role, boolean active) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole(role);
        user.setActive(active);
        return user;
    }

    private Appointment createAppointment(
            Long appointmentId,
            User patientUser,
            User doctorUser,
            String sessionType,
            String status) throws Exception {
        Specialisation specialisation = new Specialisation();
        specialisation.setName("Cardiology");

        Doctor doctor = new Doctor();
        setId(doctor, 10L);
        doctor.setUser(doctorUser);
        doctor.setDisplayName("Dr. Synthetic Specialist");
        doctor.setSlmcNumber("SLMC-99881");
        doctor.setSpecialisation(specialisation);

        Session session = new Session();
        setId(session, 20L);
        session.setDoctor(doctor);
        session.setSessionDate(LocalDate.of(2026, 12, 12));
        session.setStartTime(LocalTime.of(18, 0));
        session.setEndTime(LocalTime.of(20, 0));
        session.setSessionType(sessionType);

        Patient patient = new Patient();
        setId(patient, 30L);
        patient.setUser(patientUser);
        patient.setFullNameCiphertext(encryptionService.encrypt("Synthetic Patient"));

        Appointment appointment = new Appointment();
        setId(appointment, appointmentId);
        appointment.setPatient(patient);
        appointment.setSession(session);
        appointment.setAppointmentNumber(4);
        appointment.setBookingReference("MC-20261212-20-04-SYNTH");
        appointment.setStatus(status);
        return appointment;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
