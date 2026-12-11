package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.ManagerFeedbackResponse;
import com.medichannel.backend.dto.ManagerNoticeRequest;
import com.medichannel.backend.dto.ManagerNoticeResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.PublicFeedbackResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.Notice;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.NoticeRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.time.Clock;
import java.time.Instant;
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
class ManagerNoticeAndFeedbackServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-10T04:00:00Z"), ZoneOffset.UTC);

    @Mock
    private NoticeRepository noticeRepository;

    @Mock
    private FeedbackRepository feedbackRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private SpecialisationRepository specialisationRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private PersonalDataEncryptionService personalDataEncryptionService;

    @Mock
    private AuditLogRepository auditLogRepository;

    private ManagerNoticeService noticeService;
    private ManagerFeedbackService feedbackService;
    private PublicFeedbackService publicFeedbackService;

    @BeforeEach
    void setUp() {
        noticeService = new ManagerNoticeService(noticeRepository, auditLogRepository, FIXED_CLOCK);
        feedbackService = new ManagerFeedbackService(
                feedbackRepository,
                doctorRepository,
                specialisationRepository,
                appointmentRepository,
                patientRepository,
                personalDataEncryptionService,
                auditLogRepository);
        publicFeedbackService = new PublicFeedbackService(
                feedbackRepository,
                doctorRepository,
                specialisationRepository);
    }

    @Test
    void noticeCreateUpdatePublishToggleAndDeletePersistAuditLogsAndHandleMissing() {
        when(noticeRepository.saveAndFlush(any(Notice.class))).thenAnswer(invocation -> {
            Notice notice = invocation.getArgument(0);
            if (notice.getId() == null) {
                ReflectionTestUtils.setField(notice, "id", 11L);
            }
            return notice;
        });

        ManagerNoticeResponse created = noticeService.create(
                new ManagerNoticeRequest("Clinic Hours", "Open 8am to 5pm", false),
                99L,
                "127.0.0.1");
        assertEquals(11L, created.id());
        assertFalse(created.published());
        assertNull(created.publishedAt());

        Notice stored = new Notice();
        ReflectionTestUtils.setField(stored, "id", 11L);
        stored.setCreatedBy(99L);
        stored.setTitle("Clinic Hours");
        stored.setContent("Open 8am to 5pm");
        stored.setPublished(false);

        when(noticeRepository.findById(11L)).thenReturn(Optional.of(stored));

        ManagerNoticeResponse updated = noticeService.update(
                11L,
                new ManagerNoticeRequest("Updated Hours", "Open 8am to 6pm", null),
                99L,
                "127.0.0.1");
        assertEquals("Updated Hours", updated.title());

        ManagerNoticeResponse published = noticeService.updatePublishStatus(11L, true, 99L, "127.0.0.1");
        assertTrue(published.published());
        assertNotNull(published.publishedAt());

        ManagerNoticeResponse unpublished = noticeService.updatePublishStatus(11L, false, 99L, "127.0.0.1");
        assertFalse(unpublished.published());
        assertNull(unpublished.publishedAt());

        noticeService.delete(11L, 99L, "127.0.0.1");
        verify(noticeRepository).delete(stored);

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository, times(5)).saveAndFlush(auditCaptor.capture());
        assertEquals("NOTICE_CREATED", auditCaptor.getAllValues().get(0).getAction());
        assertEquals("NOTICE_UPDATED", auditCaptor.getAllValues().get(1).getAction());
        assertEquals("NOTICE_PUBLISHED", auditCaptor.getAllValues().get(2).getAction());
        assertEquals("NOTICE_UNPUBLISHED", auditCaptor.getAllValues().get(3).getAction());
        assertEquals("NOTICE_DELETED", auditCaptor.getAllValues().get(4).getAction());

        when(noticeRepository.findById(404L)).thenReturn(Optional.empty());
        assertThrows(
                ResourceNotFoundException.class,
                () -> noticeService.updatePublishStatus(404L, true, 99L, null));
    }

    @Test
    void feedbackModerationUpdatesStatusDeletesWithAuditAndExcludesClinicalPii() {
        Specialisation spec = new Specialisation();
        ReflectionTestUtils.setField(spec, "id", 2L);
        spec.setName("Cardiology");

        Doctor doctor = new Doctor();
        ReflectionTestUtils.setField(doctor, "id", 12L);
        doctor.setSpecialisationId(2L);
        doctor.setDisplayName("Dr Kavinda");

        Patient patient = new Patient();
        patient.setId(81L);
        patient.setFullNameCiphertext("enc:Nimal Perera");
        patient.setPhoneCiphertext("enc:0771234567");
        patient.setNicCiphertext("enc:912345678V");

        Appointment appointment = new Appointment();
        appointment.setId(201L);
        appointment.setPatientId(81L);
        appointment.setReasonCiphertext("enc:Secret visit reason");

        Feedback feedback = new Feedback(
                201L,
                12L,
                5,
                "Very attentive doctor",
                "pending",
                OffsetDateTime.now(ZoneOffset.UTC));
        ReflectionTestUtils.setField(feedback, "id", 31L);

        when(feedbackRepository.findByIdForUpdate(31L)).thenReturn(Optional.of(feedback));
        when(feedbackRepository.saveAndFlush(feedback)).thenReturn(feedback);
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(doctor));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(spec));
        when(appointmentRepository.findById(201L)).thenReturn(Optional.of(appointment));
        when(patientRepository.findById(81L)).thenReturn(Optional.of(patient));
        when(personalDataEncryptionService.decrypt("enc:Nimal Perera")).thenReturn("Nimal Perera");

        ManagerFeedbackResponse approved = feedbackService.approve(31L, 99L, "127.0.0.1");
        assertEquals("approved", approved.status());
        assertEquals("Nimal Perera", approved.patientName());
        assertFalse(approved.toString().contains("Secret visit reason"));
        assertFalse(approved.toString().contains("912345678V"));
        assertFalse(approved.toString().contains("0771234567"));

        ManagerFeedbackResponse hidden = feedbackService.hide(31L, 99L, "127.0.0.1");
        assertEquals("hidden", hidden.status());

        feedbackService.delete(31L, 99L, "127.0.0.1");
        verify(feedbackRepository).delete(feedback);

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository, times(3)).saveAndFlush(auditCaptor.capture());
        assertEquals("FEEDBACK_APPROVED", auditCaptor.getAllValues().get(0).getAction());
        assertEquals("FEEDBACK_HIDDEN", auditCaptor.getAllValues().get(1).getAction());
        assertEquals("FEEDBACK_DELETED", auditCaptor.getAllValues().get(2).getAction());
    }

    @Test
    void publicFeedbackReturnsOnlyApprovedFeedbackWithDoctorMetadata() {
        Specialisation spec = new Specialisation();
        ReflectionTestUtils.setField(spec, "id", 2L);
        spec.setName("Cardiology");

        Doctor doctor = new Doctor();
        ReflectionTestUtils.setField(doctor, "id", 12L);
        doctor.setSpecialisationId(2L);
        doctor.setDisplayName("Dr Kavinda");

        Feedback approved = new Feedback(
                201L,
                12L,
                5,
                "Excellent consultation",
                "approved",
                OffsetDateTime.now(ZoneOffset.UTC));
        ReflectionTestUtils.setField(approved, "id", 31L);

        when(feedbackRepository.findApprovedFeedback(true, 12L, PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(approved)));
        when(doctorRepository.findAllById(Set.of(12L))).thenReturn(List.of(doctor));
        when(specialisationRepository.findAllById(Set.of(2L))).thenReturn(List.of(spec));

        PageResponse<PublicFeedbackResponse> page = publicFeedbackService.listApproved(12L, 0, 20);
        assertEquals(1, page.content().size());
        PublicFeedbackResponse item = page.content().get(0);
        assertEquals("Dr Kavinda", item.doctorName());
        assertEquals("Cardiology", item.specialisationName());
        assertEquals(5, item.rating());
    }
}
