package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.config.ClinicalEncryptionProperties;
import com.medichannel.backend.dto.ChatMessageResponse;
import com.medichannel.backend.dto.ConsultationNotesRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.ChatMessage;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.ConsultationNoteRevision;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.ChatMessageRepository;
import com.medichannel.backend.repository.ConsultationNoteRevisionRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import com.medichannel.backend.repository.SessionRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class DoctorConsultationServiceUnitTest {

    private static final long DOCTOR_USER_ID = 77L;
    private static final long DOCTOR_ID = 11L;
    private static final long SESSION_ID = 201L;
    private static final long APPOINTMENT_ID = 301L;
    private static final long CONSULTATION_ID = 909L;
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private DoctorScheduleService schedule;
    @Mock
    private SessionRepository sessions;
    @Mock
    private AppointmentRepository appointments;
    @Mock
    private ConsultationRepository consultations;
    @Mock
    private ChatMessageRepository messages;
    @Mock
    private ConsultationNoteRevisionRepository revisions;
    @Mock
    private AuditLogRepository auditLogs;
    @Mock
    private ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

    private ClinicalEncryptionService encryption;
    private DoctorConsultationService service;

    @BeforeEach
    void setUp() {
        ClinicalEncryptionProperties props = new ClinicalEncryptionProperties(
                "BAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQ=");
        encryption = new ClinicalEncryptionService(props);

        service = new DoctorConsultationService(
                schedule,
                sessions,
                appointments,
                consultations,
                messages,
                revisions,
                encryption,
                auditLogs,
                messagingTemplateProvider,
                CLOCK);
    }

    @Test
    void noteHistoryLogsConsultationIdNotAppointmentId() throws Exception {
        Session session = onlineSession();
        Appointment appointment = appointment("COMPLETED");
        Consultation consultation = consultation(OffsetDateTime.parse("2026-12-11T09:00:00Z"),
                OffsetDateTime.parse("2026-12-11T09:30:00Z"));

        when(schedule.doctorIdFor(DOCTOR_USER_ID)).thenReturn(DOCTOR_ID);
        when(sessions.findByIdAndDoctorId(SESSION_ID, DOCTOR_ID)).thenReturn(Optional.of(session));
        when(appointments.findByIdAndSessionId(APPOINTMENT_ID, SESSION_ID)).thenReturn(Optional.of(appointment));
        when(consultations.findByAppointmentId(APPOINTMENT_ID)).thenReturn(Optional.of(consultation));
        when(revisions.findByAppointmentIdOrderByEditedAtDescIdDesc(eq(APPOINTMENT_ID), any()))
                .thenReturn(List.of());

        service.noteHistory(DOCTOR_USER_ID, SESSION_ID, APPOINTMENT_ID);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogs).save(captor.capture());
        AuditLog saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(DOCTOR_USER_ID);
        assertThat(saved.getAction()).isEqualTo("CONSULTATION_OPENED");
        assertThat(saved.getEntityType()).isEqualTo("CONSULTATION");
        assertThat(saved.getEntityId()).isEqualTo(CONSULTATION_ID);
    }

    @Test
    void saveNotesRejectsWritesOnceConsultationHasEnded() throws Exception {
        Session session = onlineSession();
        Appointment appointment = appointment("COMPLETED");
        Consultation consultation = consultation(
                OffsetDateTime.parse("2026-12-11T09:00:00Z"),
                OffsetDateTime.parse("2026-12-11T09:30:00Z"));

        when(schedule.doctorIdFor(DOCTOR_USER_ID)).thenReturn(DOCTOR_ID);
        when(sessions.findByIdAndDoctorIdForUpdate(SESSION_ID, DOCTOR_ID)).thenReturn(Optional.of(session));
        when(sessions.findByIdAndDoctorId(SESSION_ID, DOCTOR_ID)).thenReturn(Optional.of(session));
        when(appointments.findByIdAndSessionId(APPOINTMENT_ID, SESSION_ID)).thenReturn(Optional.of(appointment));
        when(consultations.findByAppointmentId(APPOINTMENT_ID)).thenReturn(Optional.of(consultation));

        assertThatThrownBy(() -> service.saveNotes(
                DOCTOR_USER_ID,
                SESSION_ID,
                APPOINTMENT_ID,
                new ConsultationNotesRequest("Updated", "Rest", "Rx")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        verify(revisions, never()).save(any(ConsultationNoteRevision.class));
    }

    @Test
    void sendChatMessageFlushesBeforeBroadcastingPersistedId() throws Exception {
        Session session = onlineSession();
        Appointment appointment = appointment("IN_CONSULTATION");
        Consultation consultation = consultation(OffsetDateTime.parse("2026-12-11T09:00:00Z"), null);
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);

        when(schedule.doctorIdFor(DOCTOR_USER_ID)).thenReturn(DOCTOR_ID);
        when(sessions.findByIdAndDoctorIdForUpdate(SESSION_ID, DOCTOR_ID)).thenReturn(Optional.of(session));
        when(sessions.findByIdAndDoctorId(SESSION_ID, DOCTOR_ID)).thenReturn(Optional.of(session));
        when(sessions.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(appointments.findByIdAndSessionId(APPOINTMENT_ID, SESSION_ID)).thenReturn(Optional.of(appointment));
        when(consultations.findByAppointmentId(APPOINTMENT_ID)).thenReturn(Optional.of(consultation));
        when(messagingTemplateProvider.getIfAvailable()).thenReturn(template);
        when(messages.saveAndFlush(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage msg = inv.getArgument(0, ChatMessage.class);
            setField(msg, "id", 555L);
            return msg;
        });

        ChatMessageResponse response =
                service.sendChatMessage(DOCTOR_USER_ID, SESSION_ID, APPOINTMENT_ID, "Please share symptoms");

        assertThat(response.id()).isEqualTo(555L);
        assertThat(response.mine()).isTrue();
        assertThat(response.message()).isEqualTo("Please share symptoms");

        ArgumentCaptor<Object> payloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(template).convertAndSend(
                eq("/topic/consultations/" + APPOINTMENT_ID + "/messages"),
                payloadCaptor.capture());
        @SuppressWarnings("unchecked")
        Map<String, Object> broadcast = (Map<String, Object>) payloadCaptor.getValue();
        assertThat(broadcast.get("id")).isEqualTo(555L);
        assertThat(broadcast.get("senderRole")).isEqualTo("DOCTOR");
    }

    private static Session onlineSession() {
        Session session = new Session();
        session.setId(SESSION_ID);
        session.setDoctorId(DOCTOR_ID);
        session.setSessionType("ONLINE");
        session.setStatus("IN_PROGRESS");
        return session;
    }

    private static Appointment appointment(String status) {
        Appointment appointment = new Appointment();
        appointment.setId(APPOINTMENT_ID);
        appointment.setSessionId(SESSION_ID);
        appointment.setAppointmentNumber(1);
        appointment.setStatus(status);
        return appointment;
    }

    private static Consultation consultation(OffsetDateTime startedAt, OffsetDateTime endedAt) throws Exception {
        Consultation consultation = new Consultation(APPOINTMENT_ID, startedAt);
        setField(consultation, "id", CONSULTATION_ID);
        if (endedAt != null) {
            consultation.end(endedAt);
        }
        return consultation;
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
