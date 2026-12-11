package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CancelManagerSessionRequest;
import com.medichannel.backend.dto.CreateManagerSessionRequest;
import com.medichannel.backend.dto.DelayManagerSessionRequest;
import com.medichannel.backend.dto.ManagerSessionResponse;
import com.medichannel.backend.dto.UpdateManagerSessionRequest;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ManagerSessionServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-10T03:00:00Z"), ZoneOffset.UTC);

    @Mock
    private SessionRepository sessionRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private SpecialisationRepository specialisationRepository;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    private ManagerSessionService service;
    private Doctor activeDoctor;
    private Room activeRoom;
    private Specialisation specialisation;

    @BeforeEach
    void setUp() {
        service = new ManagerSessionService(
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                roomRepository,
                appointmentRepository,
                auditLogRepository,
                FIXED_CLOCK);

        activeDoctor = new Doctor();
        ReflectionTestUtils.setField(activeDoctor, "id", 12L);
        activeDoctor.setSpecialisationId(2L);
        activeDoctor.setDisplayName("Dr Kavinda");
        activeDoctor.setActive(true);

        activeRoom = new Room();
        ReflectionTestUtils.setField(activeRoom, "id", 3L);
        activeRoom.setRoomNumber("R-101");
        activeRoom.setActive(true);

        specialisation = new Specialisation();
        ReflectionTestUtils.setField(specialisation, "id", 2L);
        specialisation.setName("Cardiology");
        specialisation.setActive(true);
    }

    @Test
    void createPhysicalAndOnlineSessionsEnforceRoomAndOverlapRulesAndWriteAuditLog() {
        LocalDate futureDate = LocalDate.of(2026, 12, 15);
        when(doctorRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(activeDoctor));
        when(roomRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(activeRoom));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(specialisation));
        when(sessionRepository.existsDoctorOverlap(12L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .thenReturn(false);
        when(sessionRepository.existsRoomOverlap(3L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .thenReturn(false);
        when(sessionRepository.saveAndFlush(any(Session.class))).thenAnswer(invocation -> {
            Session saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 55L);
            return saved;
        });

        ManagerSessionResponse createdPhysical = service.create(
                new CreateManagerSessionRequest(
                        12L, 3L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0),
                        "PHYSICAL", 15, 20, new BigDecimal("3500.00")),
                99L,
                "127.0.0.1");

        assertEquals(55L, createdPhysical.id());
        assertEquals("SCHEDULED", createdPhysical.status());
        assertEquals("R-101", createdPhysical.roomNumber());
        assertEquals(0L, createdPhysical.bookedCount());
        assertEquals(0, createdPhysical.currentAppointmentNumber());

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).saveAndFlush(auditCaptor.capture());
        assertEquals("SESSION_CREATED", auditCaptor.getValue().getAction());
        assertEquals("SESSION", auditCaptor.getValue().getEntityType());
        assertEquals(55L, auditCaptor.getValue().getEntityId());

        ManagerSessionResponse createdOnline = service.create(
                new CreateManagerSessionRequest(
                        12L, null, futureDate, LocalTime.of(14, 0), LocalTime.of(16, 0),
                        "ONLINE", 15, 10, new BigDecimal("2500.00")),
                99L,
                "127.0.0.1");
        assertNull(createdOnline.roomId());
        assertEquals("ONLINE", createdOnline.sessionType());

        InvalidRequestException missingRoom = assertThrows(
                InvalidRequestException.class,
                () -> service.create(
                        new CreateManagerSessionRequest(
                                12L, null, futureDate, LocalTime.of(17, 0), LocalTime.of(18, 0),
                                "PHYSICAL", 15, 10, new BigDecimal("2500.00")),
                        99L,
                        null));
        assertEquals("Room is required for physical sessions", missingRoom.getFieldErrors().get("roomId"));

        when(sessionRepository.existsDoctorOverlap(12L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .thenReturn(true);
        ResourceConflictException doctorConflict = assertThrows(
                ResourceConflictException.class,
                () -> service.create(
                        new CreateManagerSessionRequest(
                                12L, 3L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0),
                                "PHYSICAL", 15, 20, new BigDecimal("3500.00")),
                        99L,
                        null));
        assertNotNull(doctorConflict.getFieldErrors().get("doctorId"));

        when(sessionRepository.existsDoctorOverlap(12L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .thenReturn(false);
        when(sessionRepository.existsRoomOverlap(3L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .thenReturn(true);
        ResourceConflictException roomConflict = assertThrows(
                ResourceConflictException.class,
                () -> service.create(
                        new CreateManagerSessionRequest(
                                12L, 3L, futureDate, LocalTime.of(9, 0), LocalTime.of(12, 0),
                                "PHYSICAL", 15, 20, new BigDecimal("3500.00")),
                        99L,
                        null));
        assertNotNull(roomConflict.getFieldErrors().get("roomId"));
    }

    @Test
    void updateEnforcesCapacityAndOverlapExcludingSelf() {
        Session existing = scheduledSession(55L);
        AppointmentRepository.SessionBookedCountProjection bookedCountRow =
                new AppointmentRepository.SessionBookedCountProjection() {
                    @Override
                    public Long getSessionId() {
                        return 55L;
                    }

                    @Override
                    public Long getBookedCount() {
                        return 5L;
                    }
                };

        when(sessionRepository.findByIdForUpdate(55L)).thenReturn(Optional.of(existing));
        when(doctorRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(activeDoctor));
        when(roomRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(activeRoom));
        when(appointmentRepository.countActiveBySessionIds(List.of(55L))).thenReturn(List.of(bookedCountRow));

        ResourceConflictException tooSmall = assertThrows(
                ResourceConflictException.class,
                () -> service.update(
                        55L,
                        new UpdateManagerSessionRequest(
                                12L, 3L, LocalDate.of(2026, 12, 15),
                                LocalTime.of(9, 0), LocalTime.of(12, 0),
                                "PHYSICAL", 15, 4, new BigDecimal("3500.00")),
                        99L,
                        "127.0.0.1"));
        assertNotNull(tooSmall.getFieldErrors().get("maxPatients"));

        when(sessionRepository.existsDoctorOverlapExcludingSession(
                12L, LocalDate.of(2026, 12, 15), LocalTime.of(10, 0), LocalTime.of(13, 0), 55L))
                .thenReturn(false);
        when(sessionRepository.existsRoomOverlapExcludingSession(
                3L, LocalDate.of(2026, 12, 15), LocalTime.of(10, 0), LocalTime.of(13, 0), 55L))
                .thenReturn(false);
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(specialisation));
        when(sessionRepository.saveAndFlush(existing)).thenReturn(existing);

        ManagerSessionResponse updated = service.update(
                55L,
                new UpdateManagerSessionRequest(
                        12L, 3L, LocalDate.of(2026, 12, 15),
                        LocalTime.of(10, 0), LocalTime.of(13, 0),
                        "PHYSICAL", 15, 25, new BigDecimal("3500.00")),
                99L,
                "127.0.0.1");
        assertEquals(25, updated.maxPatients());
        assertEquals(5L, updated.bookedCount());

        existing.setStatus("COMPLETED");
        assertThrows(ResourceConflictException.class, () -> service.update(
                55L,
                new UpdateManagerSessionRequest(
                        12L, 3L, LocalDate.of(2026, 12, 15),
                        LocalTime.of(10, 0), LocalTime.of(13, 0),
                        "PHYSICAL", 15, 25, new BigDecimal("3500.00")),
                99L,
                null));
    }

    @Test
    void delayAndCancelSessionUpdateAppointmentsAndWriteAuditLogs() {
        Session existing = scheduledSession(55L);
        Appointment first = new Appointment();
        first.setId(201L);
        first.setAppointmentNumber(1);
        first.setStatus("BOOKED");

        Appointment second = new Appointment();
        second.setId(202L);
        second.setAppointmentNumber(2);
        second.setStatus("ARRIVED");

        when(sessionRepository.findByIdForUpdate(55L)).thenReturn(Optional.of(existing));
        when(appointmentRepository.findBySessionIdAndStatusInForUpdate(
                eq(55L), eq(List.of("BOOKED", "ARRIVED", "IN_CONSULTATION"))))
                .thenReturn(List.of(first, second));
        when(sessionRepository.saveAndFlush(existing)).thenReturn(existing);
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(activeDoctor));
        when(roomRepository.findById(3L)).thenReturn(Optional.of(activeRoom));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(specialisation));

        ManagerSessionResponse delayed = service.delaySession(
                55L, new DelayManagerSessionRequest(25, "Doctor delayed"), 99L, "127.0.0.1");
        assertEquals(25, delayed.delayMinutes());
        assertEquals("SCHEDULED", delayed.status());
        assertEquals(2L, delayed.bookedCount());

        ManagerSessionResponse cancelled = service.cancelSession(
                55L, new CancelManagerSessionRequest("Emergency"), 99L, "127.0.0.1");
        assertEquals("CANCELLED", cancelled.status());
        assertEquals(0L, cancelled.bookedCount());
        assertEquals("CANCELLED", first.getStatus());
        assertEquals("CANCELLED", second.getStatus());
        assertNotNull(first.getCancelledAt());
        assertNotNull(second.getCancelledAt());

        verify(appointmentRepository).saveAll(List.of(first, second));

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository, org.mockito.Mockito.times(2)).saveAndFlush(auditCaptor.capture());
        assertEquals("SESSION_DELAYED", auditCaptor.getAllValues().get(0).getAction());
        assertEquals("SESSION_CANCELLED", auditCaptor.getAllValues().get(1).getAction());

        assertThrows(
                ResourceConflictException.class,
                () -> service.cancelSession(55L, null, 99L, null));
    }

    @Test
    void delaySessionAllowsOpenSessions() {
        Session openSession = scheduledSession(56L);
        openSession.setStatus("OPEN");
        when(sessionRepository.findByIdForUpdate(56L)).thenReturn(Optional.of(openSession));
        when(appointmentRepository.findBySessionIdAndStatusInForUpdate(
                eq(56L), eq(List.of("BOOKED", "ARRIVED", "IN_CONSULTATION"))))
                .thenReturn(List.of());
        when(sessionRepository.saveAndFlush(openSession)).thenReturn(openSession);
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(activeDoctor));
        when(roomRepository.findById(3L)).thenReturn(Optional.of(activeRoom));
        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(specialisation));

        ManagerSessionResponse delayed = service.delaySession(
                56L, new DelayManagerSessionRequest(15, "Traffic"), 99L, "127.0.0.1");
        assertEquals("OPEN", delayed.status());
        assertEquals(15, delayed.delayMinutes());
    }

    private static Session scheduledSession(Long id) {
        Session session = new Session();
        ReflectionTestUtils.setField(session, "id", id);
        session.setDoctorId(12L);
        session.setRoomId(3L);
        session.setSessionDate(LocalDate.of(2026, 12, 15));
        session.setStartTime(LocalTime.of(9, 0));
        session.setEndTime(LocalTime.of(12, 0));
        session.setSessionType("PHYSICAL");
        session.setMinutesPerPatient(15);
        session.setMaxPatients(20);
        session.setFee(new BigDecimal("3500.00"));
        session.setDelayMinutes(0);
        session.setCurrentAppointmentNumber(0);
        session.setNextAppointmentNumber(1);
        session.setStatus("SCHEDULED");
        return session;
    }
}
