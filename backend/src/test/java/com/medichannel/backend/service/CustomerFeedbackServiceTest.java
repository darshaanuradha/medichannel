package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CustomerFeedbackResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;

class CustomerFeedbackServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

    private UserRepository userRepository;
    private AppointmentRepository appointmentRepository;
    private FeedbackRepository feedbackRepository;
    private CustomerFeedbackService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        appointmentRepository = mock(AppointmentRepository.class);
        feedbackRepository = mock(FeedbackRepository.class);

        Clock fixedClock = Clock.fixed(
                ZonedDateTime.of(2026, 12, 12, 19, 30, 0, 0, COLOMBO).toInstant(),
                COLOMBO);
        service = new CustomerFeedbackService(
                userRepository, appointmentRepository, feedbackRepository, fixedClock);

        when(feedbackRepository.saveAndFlush(any(Feedback.class)))
                .thenAnswer(invocation -> {
                    Feedback feedback = invocation.getArgument(0);
                    setId(feedback, 701L);
                    return feedback;
                });
    }

    @Test
    void submitsValidFeedbackAtBoundaryRatingsAndCommentLengthWithPendingStatus() throws Exception {
        User owner = createUser(42L, "CUSTOMER", true);
        Appointment completed1 = createAppointment(501L, owner, "COMPLETED");
        Appointment completed2 = createAppointment(502L, owner, "COMPLETED");

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(completed1));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(502L))
                .thenReturn(Optional.of(completed2));
        when(feedbackRepository.existsByAppointmentId(501L)).thenReturn(false);
        when(feedbackRepository.existsByAppointmentId(502L)).thenReturn(false);

        String maxComment = "c".repeat(1000);
        CustomerFeedbackResponse fiveStar =
                service.submitMyFeedback(42L, 501L, 5, "  " + maxComment + "  ");
        assertTrue(fiveStar.submitted());
        assertEquals(701L, fiveStar.feedbackId());
        assertEquals(5, fiveStar.rating());
        assertEquals(maxComment, fiveStar.comment());
        assertEquals("PENDING", fiveStar.status());

        CustomerFeedbackResponse oneStarNoComment =
                service.submitMyFeedback(42L, 502L, 1, "   ");
        assertEquals(1, oneStarNoComment.rating());
        assertNull(oneStarNoComment.comment());

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(feedbackRepository, org.mockito.Mockito.times(2)).saveAndFlush(captor.capture());
        // Must store lowercase 'pending' to satisfy V2 feedback_status_check
        assertEquals("pending", captor.getAllValues().get(0).getStatus());
        assertEquals("pending", captor.getAllValues().get(1).getStatus());
        assertNull(captor.getAllValues().get(1).getComment());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 6, 99})
    void rejectsOutOfRangeRatingsAndOverLengthCommentsWithoutSaving(int badRating) throws Exception {
        User owner = createUser(42L, "CUSTOMER", true);
        Appointment completed = createAppointment(501L, owner, "COMPLETED");

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(completed));

        assertThrows(
                CustomerFeedbackService.InvalidFeedbackException.class,
                () -> service.submitMyFeedback(42L, 501L, badRating, "Great doctor"));
        assertThrows(
                CustomerFeedbackService.InvalidFeedbackException.class,
                () -> service.submitMyFeedback(42L, 501L, null, "Great doctor"));
        assertThrows(
                CustomerFeedbackService.InvalidFeedbackException.class,
                () -> service.submitMyFeedback(42L, 501L, 4, "c".repeat(1001)));

        verify(feedbackRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsDuplicateFeedbackAndNonCompletedAppointments() throws Exception {
        User owner = createUser(42L, "CUSTOMER", true);
        Appointment completed = createAppointment(501L, owner, "COMPLETED");
        Appointment booked = createAppointment(502L, owner, "BOOKED");
        Appointment raceCompleted = createAppointment(503L, owner, "COMPLETED");

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(completed));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(502L))
                .thenReturn(Optional.of(booked));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(503L))
                .thenReturn(Optional.of(raceCompleted));

        when(feedbackRepository.existsByAppointmentId(501L)).thenReturn(true);
        when(feedbackRepository.existsByAppointmentId(503L)).thenReturn(false);
        when(feedbackRepository.saveAndFlush(any(Feedback.class)))
                .thenThrow(new DataIntegrityViolationException("feedback_appointment_id_key"));

        assertThrows(
                CustomerFeedbackService.DuplicateFeedbackException.class,
                () -> service.submitMyFeedback(42L, 501L, 5, "Second try"));
        assertThrows(
                CustomerFeedbackService.AppointmentNotCompletedException.class,
                () -> service.submitMyFeedback(42L, 502L, 5, "Too early"));
        assertThrows(
                CustomerFeedbackService.DuplicateFeedbackException.class,
                () -> service.submitMyFeedback(42L, 503L, 4, "Concurrent duplicate"));
    }

    @Test
    void returnsSubmittedAndUnsubmittedStatesAndDeniesNonOwnersAndStaff() throws Exception {
        User owner = createUser(42L, "CUSTOMER", true);
        User otherCustomer = createUser(43L, "CUSTOMER", true);
        User manager = createUser(99L, "MANAGER", true);
        Appointment completed = createAppointment(501L, owner, "COMPLETED");

        Feedback existing = new Feedback();
        setId(existing, 701L);
        existing.setAppointment(completed);
        existing.setDoctor(completed.getSession().getDoctor());
        existing.setRating(4);
        existing.setComment("Clear explanation");
        existing.setStatus("approved");
        existing.setCreatedAt(OffsetDateTime.parse("2026-12-12T19:30:00+05:30"));

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(userRepository.findById(43L)).thenReturn(Optional.of(otherCustomer));
        when(userRepository.findById(99L)).thenReturn(Optional.of(manager));
        when(appointmentRepository.findConsultationParticipantsByAppointmentId(501L))
                .thenReturn(Optional.of(completed));
        when(feedbackRepository.findByAppointmentId(501L))
                .thenReturn(Optional.empty(), Optional.of(existing));

        CustomerFeedbackResponse notSubmitted = service.getMyFeedback(42L, 501L);
        assertFalse(notSubmitted.submitted());
        assertEquals("Dr. Synthetic Specialist", notSubmitted.doctorName());

        CustomerFeedbackResponse submitted = service.getMyFeedback(42L, 501L);
        assertTrue(submitted.submitted());
        assertEquals(4, submitted.rating());
        assertEquals("APPROVED", submitted.status());

        assertThrows(AccessDeniedException.class, () -> service.getMyFeedback(43L, 501L));
        assertThrows(AccessDeniedException.class, () -> service.submitMyFeedback(43L, 501L, 5, "Hi"));
        assertThrows(AccessDeniedException.class, () -> service.submitMyFeedback(99L, 501L, 5, "Hi"));
    }

    private static User createUser(Long id, String role, boolean active) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole(role);
        user.setActive(active);
        return user;
    }

    private static Appointment createAppointment(Long appointmentId, User patientUser, String status)
            throws Exception {
        Doctor doctor = new Doctor();
        setId(doctor, 10L);
        doctor.setDisplayName("Dr. Synthetic Specialist");

        Session session = new Session();
        setId(session, 20L);
        session.setDoctor(doctor);

        Patient patient = new Patient();
        setId(patient, 30L);
        patient.setUser(patientUser);

        Appointment appointment = new Appointment();
        setId(appointment, appointmentId);
        appointment.setPatient(patient);
        appointment.setSession(session);
        appointment.setStatus(status);
        return appointment;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
