package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CreateFeedbackRequest;
import com.medichannel.backend.dto.CustomerChatHistoryResponse;
import com.medichannel.backend.dto.CustomerChatMessageResponse;
import com.medichannel.backend.dto.CustomerConsultationSummaryResponse;
import com.medichannel.backend.dto.CustomerFeedbackResponse;
import com.medichannel.backend.dto.SendChatMessageRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.ChatMessage;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.exception.BookingConflictException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ChatMessageRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;

@ExtendWith(MockitoExtension.class)
class CustomerConsultationServiceTest {

    private static final long USER_ID = 42L;
    private static final long PATIENT_ID = 51L;
    private static final long APPOINTMENT_ID = 101L;
    private static final long SESSION_ID = 73L;
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-06T08:00:00Z"), ZoneOffset.UTC);

    @Mock
    private PatientRepository patientRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private SessionRepository sessionRepository;
    @Mock
    private ConsultationRepository consultationRepository;
    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private FeedbackRepository feedbackRepository;
    @Mock
    private PersonalDataEncryptionService personalDataEncryptionService;
    @Mock
    private ClinicalEncryptionService clinicalEncryptionService;
    @Mock
    private ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

    private CustomerConsultationService service;
    private Patient patient;
    private Appointment appointment;
    private Session session;

    @BeforeEach
    void setUp() {
        service = new CustomerConsultationService(
                patientRepository,
                appointmentRepository,
                sessionRepository,
                consultationRepository,
                chatMessageRepository,
                feedbackRepository,
                personalDataEncryptionService,
                clinicalEncryptionService,
                messagingTemplateProvider,
                CLOCK);

        patient = new Patient();
        patient.setId(PATIENT_ID);
        patient.setUserId(USER_ID);

        appointment = new Appointment();
        appointment.setId(APPOINTMENT_ID);
        appointment.setPatientId(PATIENT_ID);
        appointment.setSessionId(SESSION_ID);
        appointment.setAppointmentNumber(3);
        appointment.setBookingReference("ref-101");
        appointment.setReasonCiphertext("enc:Mild fever");
        appointment.setStatus("IN_CONSULTATION");

        session = new Session();
        session.setId(SESSION_ID);
        session.setDoctorId(91L);
        session.setSessionType("ONLINE");

        Mockito.lenient().when(personalDataEncryptionService.encrypt(any()))
                .thenAnswer(inv -> "enc:" + inv.getArgument(0, String.class));
        Mockito.lenient().when(personalDataEncryptionService.decrypt(any()))
                .thenAnswer(inv -> inv.getArgument(0, String.class).replace("enc:", ""));
        Mockito.lenient().when(clinicalEncryptionService.encrypt(any(), any()))
                .thenAnswer(inv -> "v2:" + inv.getArgument(0, String.class));
        Mockito.lenient().when(clinicalEncryptionService.decrypt(any(), any()))
                .thenAnswer(inv -> inv.getArgument(0, String.class).replace("v2:", "").replace("enc:", ""));
        Mockito.lenient().when(patientRepository.findByUserId(USER_ID))
                .thenReturn(Optional.of(patient));
    }

    @Test
    void summaryDecryptsReasonAndClinicalFieldsForOwningCustomer() {
        SessionRepository.SessionDetailsProjection details = mock(SessionRepository.SessionDetailsProjection.class);
        when(details.getSessionDate()).thenReturn(LocalDate.of(2026, 12, 6));
        when(details.getStartTime()).thenReturn(LocalTime.of(10, 0));
        when(details.getEndTime()).thenReturn(LocalTime.of(12, 0));
        when(details.getSessionType()).thenReturn("ONLINE");
        when(details.getDoctorName()).thenReturn("Dr Example");
        when(details.getSpecialisationName()).thenReturn("General Medicine");

        Consultation consultation = new Consultation();
        consultation.setAppointmentId(APPOINTMENT_ID);
        consultation.setDiagnosisCiphertext("enc:Viral upper respiratory infection");
        consultation.setAdviceCiphertext("enc:Rest and hydrate");
        consultation.setPrescriptionCiphertext("enc:Paracetamol 500mg SOS");
        consultation.setStartedAt(OffsetDateTime.parse("2026-12-06T08:00:00Z"));

        when(appointmentRepository.findByIdAndPatientId(APPOINTMENT_ID, PATIENT_ID))
                .thenReturn(Optional.of(appointment));
        when(sessionRepository.findDetailsById(SESSION_ID)).thenReturn(Optional.of(details));
        when(consultationRepository.findByAppointmentId(APPOINTMENT_ID))
                .thenReturn(Optional.of(consultation));

        CustomerConsultationSummaryResponse response =
                service.getConsultationSummary(USER_ID, APPOINTMENT_ID);

        assertTrue(response.consultationRecorded());
        assertEquals("Mild fever", response.reason());
        assertEquals("Viral upper respiratory infection", response.diagnosis());
        assertEquals("Rest and hydrate", response.advice());
        assertEquals("Paracetamol 500mg SOS", response.prescription());
    }

    @Test
    void chatIsWritableDuringOnlineConsultationAndReadOnlyOnceCompleted() {
        when(appointmentRepository.findByIdAndPatientIdForUpdate(APPOINTMENT_ID, PATIENT_ID))
                .thenReturn(Optional.of(appointment));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(chatMessageRepository.saveAndFlush(any(ChatMessage.class)))
                .thenAnswer(inv -> inv.getArgument(0, ChatMessage.class));

        CustomerChatMessageResponse sent = service.sendChatMessage(
                USER_ID, APPOINTMENT_ID, new SendChatMessageRequest("Hello doctor"));
        assertEquals("CUSTOMER", sent.senderRole());
        assertEquals("Hello doctor", sent.message());

        appointment.setStatus("COMPLETED");
        org.junit.jupiter.api.Assertions.assertThrows(
                BookingConflictException.class,
                () -> service.sendChatMessage(
                        USER_ID, APPOINTMENT_ID, new SendChatMessageRequest("After end")));

        when(appointmentRepository.findByIdAndPatientId(APPOINTMENT_ID, PATIENT_ID))
                .thenReturn(Optional.of(appointment));
        when(chatMessageRepository.findByAppointmentIdOrderBySentAtAscIdAsc(APPOINTMENT_ID))
                .thenReturn(List.of(new ChatMessage(
                        APPOINTMENT_ID, USER_ID, "enc:Hello doctor", OffsetDateTime.now(CLOCK))));

        CustomerChatHistoryResponse history = service.getChatMessages(USER_ID, APPOINTMENT_ID);
        assertEquals(false, history.canSendMessages());
        assertEquals(1, history.messages().size());
    }

    @Test
    void chatRoomCannotBeOpenedBeforeDoctorStartsOnlineAppointment() {
        when(appointmentRepository.findByIdAndPatientId(APPOINTMENT_ID, PATIENT_ID))
                .thenReturn(Optional.of(appointment));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));

        appointment.setStatus("BOOKED");
        org.junit.jupiter.api.Assertions.assertThrows(
                BookingConflictException.class,
                () -> service.getChatMessages(USER_ID, APPOINTMENT_ID));

        appointment.setStatus("CANCELLED");
        org.junit.jupiter.api.Assertions.assertThrows(
                BookingConflictException.class,
                () -> service.getChatMessages(USER_ID, APPOINTMENT_ID));
    }

    @Test
    void feedbackRequiresCompletedAppointmentAndAllowsOnlyOneSubmission() {
        appointment.setStatus("COMPLETED");
        when(appointmentRepository.findByIdAndPatientIdForUpdate(APPOINTMENT_ID, PATIENT_ID))
                .thenReturn(Optional.of(appointment));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(feedbackRepository.existsByAppointmentId(APPOINTMENT_ID)).thenReturn(false, true);
        when(feedbackRepository.saveAndFlush(any(Feedback.class)))
                .thenAnswer(inv -> inv.getArgument(0, Feedback.class));

        CustomerFeedbackResponse created = service.submitFeedback(
                USER_ID, APPOINTMENT_ID, new CreateFeedbackRequest(5, "Very helpful"));
        assertEquals(5, created.rating());
        assertEquals("Very helpful", created.comment());

        org.junit.jupiter.api.Assertions.assertThrows(
                BookingConflictException.class,
                () -> service.submitFeedback(
                        USER_ID, APPOINTMENT_ID, new CreateFeedbackRequest(4, "Duplicate")));
    }
}
