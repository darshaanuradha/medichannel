package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.DoctorAppointmentQueueItem;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.UpdateAppointmentStatusRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.exception.AppointmentNotFoundException;
import com.medichannel.backend.exception.BookingConflictException;
import com.medichannel.backend.exception.SessionNotFoundException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.SessionRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class DoctorAppointmentServiceTest {

    private static final long USER_ID = 24L;
    private static final long DOCTOR_ID = 91L;
    private static final long OTHER_DOCTOR_ID = 92L;
    private static final long SESSION_ID = 73L;
    private static final long APPOINTMENT_ID = 101L;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private SessionRepository sessionRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    private DoctorAppointmentService service;
    private Doctor doctor;
    private Session session;

    @BeforeEach
    void setUp() {
        service = new DoctorAppointmentService(
                doctorRepository, sessionRepository, appointmentRepository);
        doctor = mock(Doctor.class);
        when(doctor.getId()).thenReturn(DOCTOR_ID);
        session = new Session();
        session.setId(SESSION_ID);
        session.setDoctorId(DOCTOR_ID);
        session.setSessionType("PHYSICAL");
    }

    @Test
    void queueIsScopedToTheAuthenticatedDoctorsSessionAndReturnsMinimalPatientData() {
        stubDoctor();
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        AppointmentRepository.DoctorQueueProjection row =
                mock(AppointmentRepository.DoctorQueueProjection.class);
        when(row.getAppointmentId()).thenReturn(APPOINTMENT_ID);
        when(row.getSessionId()).thenReturn(SESSION_ID);
        when(row.getPatientId()).thenReturn(51L);
        when(row.getAppointmentNumber()).thenReturn(2);
        when(row.getAppointmentStatus()).thenReturn("ARRIVED");
        when(row.getSessionType()).thenReturn("PHYSICAL");
        when(appointmentRepository.findDoctorQueue(
                        SESSION_ID, DOCTOR_ID, PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        PageResponse<DoctorAppointmentQueueItem> result =
                service.findSessionQueue(USER_ID, SESSION_ID, 0, 20);

        assertEquals(1, result.totalElements());
        assertEquals(51L, result.content().get(0).patientId());
        assertEquals(2, result.content().get(0).appointmentNumber());
        assertEquals("ARRIVED", result.content().get(0).status());
        verify(appointmentRepository).findDoctorQueue(
                SESSION_ID, DOCTOR_ID, PageRequest.of(0, 20));
    }

    @Test
    void doctorCannotViewAnotherDoctorsSessionQueue() {
        stubDoctor();
        session.setDoctorId(OTHER_DOCTOR_ID);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));

        assertThrows(
                SessionNotFoundException.class,
                () -> service.findSessionQueue(USER_ID, SESSION_ID, 0, 20));

        verify(appointmentRepository, never()).findDoctorQueue(
                SESSION_ID, DOCTOR_ID, PageRequest.of(0, 20));
    }

    @Test
    void physicalAppointmentCanStartOnlyAfterReceptionMarksItArrived() {
        Appointment appointment = appointment("ARRIVED", SESSION_ID);
        stubStatusUpdate(appointment);

        service.updateAppointmentStatus(
                USER_ID,
                APPOINTMENT_ID,
                new UpdateAppointmentStatusRequest("IN_CONSULTATION"));

        assertEquals("IN_CONSULTATION", appointment.getStatus());
        verify(appointmentRepository).saveAndFlush(appointment);
    }

    @Test
    void onlineAppointmentCanMoveDirectlyFromBookedToConsultation() {
        session.setSessionType("ONLINE");
        Appointment appointment = appointment("BOOKED", SESSION_ID);
        stubStatusUpdate(appointment);

        service.updateAppointmentStatus(
                USER_ID,
                APPOINTMENT_ID,
                new UpdateAppointmentStatusRequest("IN_CONSULTATION"));

        assertEquals("IN_CONSULTATION", appointment.getStatus());
        verify(appointmentRepository).saveAndFlush(appointment);
    }

    @Test
    void appointmentCanCompleteOnlyFromConsultation() {
        Appointment appointment = appointment("IN_CONSULTATION", SESSION_ID);
        stubStatusUpdate(appointment);

        service.updateAppointmentStatus(
                USER_ID,
                APPOINTMENT_ID,
                new UpdateAppointmentStatusRequest("COMPLETED"));

        assertEquals("COMPLETED", appointment.getStatus());
        verify(appointmentRepository).saveAndFlush(appointment);
    }

    @Test
    void noShowIsAllowedOnlyBeforeConsultation() {
        Appointment appointment = appointment("BOOKED", SESSION_ID);
        stubStatusUpdate(appointment);

        service.updateAppointmentStatus(
                USER_ID,
                APPOINTMENT_ID,
                new UpdateAppointmentStatusRequest("NO_SHOW"));

        assertEquals("NO_SHOW", appointment.getStatus());
    }

    @Test
    void onlineBookedAppointmentCanBeMarkedNoShowBeforeConsultation() {
        session.setSessionType("ONLINE");
        Appointment appointment = appointment("BOOKED", SESSION_ID);
        stubStatusUpdate(appointment);

        service.updateAppointmentStatus(
                USER_ID,
                APPOINTMENT_ID,
                new UpdateAppointmentStatusRequest("NO_SHOW"));

        assertEquals("NO_SHOW", appointment.getStatus());
    }

    @Test
    void doctorCannotSkipPhysicalCheckInOrCompleteAnUnstartedAppointment() {
        Appointment appointment = appointment("BOOKED", SESSION_ID);
        stubStatusUpdate(appointment);

        assertThrows(
                BookingConflictException.class,
                () -> service.updateAppointmentStatus(
                        USER_ID,
                        APPOINTMENT_ID,
                        new UpdateAppointmentStatusRequest("IN_CONSULTATION")));

        assertThrows(
                BookingConflictException.class,
                () -> service.updateAppointmentStatus(
                        USER_ID,
                        APPOINTMENT_ID,
                        new UpdateAppointmentStatusRequest("COMPLETED")));

        verify(appointmentRepository, never()).saveAndFlush(appointment);
    }

    @Test
    void noShowCannotBeAppliedAfterConsultationHasStarted() {
        Appointment appointment = appointment("IN_CONSULTATION", SESSION_ID);
        stubStatusUpdate(appointment);

        assertThrows(
                BookingConflictException.class,
                () -> service.updateAppointmentStatus(
                        USER_ID,
                        APPOINTMENT_ID,
                        new UpdateAppointmentStatusRequest("NO_SHOW")));

        verify(appointmentRepository, never()).saveAndFlush(appointment);
    }

    @Test
    void doctorCannotUpdateAnotherDoctorsAppointment() {
        Appointment appointment = appointment("ARRIVED", SESSION_ID);
        stubDoctor();
        when(appointmentRepository.findByIdForUpdate(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment));
        session.setDoctorId(OTHER_DOCTOR_ID);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));

        assertThrows(
                AppointmentNotFoundException.class,
                () -> service.updateAppointmentStatus(
                        USER_ID,
                        APPOINTMENT_ID,
                        new UpdateAppointmentStatusRequest("IN_CONSULTATION")));

        verify(appointmentRepository, never()).saveAndFlush(appointment);
    }

    private void stubDoctor() {
        when(doctorRepository.findByUserId(USER_ID)).thenReturn(Optional.of(doctor));
    }

    private void stubStatusUpdate(Appointment appointment) {
        stubDoctor();
        when(appointmentRepository.findByIdForUpdate(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
    }

    private static Appointment appointment(String status, Long sessionId) {
        Appointment appointment = new Appointment();
        appointment.setId(APPOINTMENT_ID);
        appointment.setSessionId(sessionId);
        appointment.setStatus(status);
        return appointment;
    }
}
