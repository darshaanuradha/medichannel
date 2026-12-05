package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.PublicDoctorSearchResponse;
import com.medichannel.backend.dto.PublicSessionDetailResponse;
import com.medichannel.backend.dto.PublicSessionSummaryResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PublicDiscoveryServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final Instant FIXED_INSTANT =
            ZonedDateTime.of(2026, 12, 10, 8, 59, 59, 0, COLOMBO).toInstant();

    private DoctorRepository doctorRepository;
    private SessionRepository sessionRepository;
    private SpecialisationRepository specialisationRepository;
    private PublicDiscoveryService service;

    @BeforeEach
    void setUp() {
        doctorRepository = mock(DoctorRepository.class);
        sessionRepository = mock(SessionRepository.class);
        specialisationRepository = mock(SpecialisationRepository.class);
        service = new PublicDiscoveryService(
                doctorRepository,
                sessionRepository,
                specialisationRepository,
                Clock.fixed(FIXED_INSTANT, COLOMBO));
    }

    @Test
    void combinesNameSpecialisationDateAndTypeFiltersWithPaginationAndSorting() throws Exception {
        Specialisation cardiology = createSpecialisation(1L, "Cardiology", true);
        Specialisation dermatology = createSpecialisation(2L, "Dermatology", true);
        Doctor drAlpha = createDoctor(10L, "Dr. Alpha Perera", "SLMC-1", cardiology, new BigDecimal("4500.00"), true);
        Doctor drBeta = createDoctor(11L, "Dr. Beta Silva", "SLMC-2", cardiology, new BigDecimal("3000.00"), true);
        Doctor drGamma = createDoctor(12L, "Dr. Gamma Fernando", "SLMC-3", dermatology, new BigDecimal("3500.00"), true);

        Room room = createRoom(100L, "C-204", "2nd Floor", true);
        Session physical = createSession(
                201L, drAlpha, room, LocalDate.of(2026, 12, 11),
                LocalTime.of(9, 0), LocalTime.of(12, 0), "PHYSICAL", 20, 10, 4, "OPEN");
        Session online = createSession(
                202L, drBeta, null, LocalDate.of(2026, 12, 11),
                LocalTime.of(18, 0), LocalTime.of(20, 0), "ONLINE", 12, 10, 2, "SCHEDULED");

        when(doctorRepository.findAllActiveWithActiveSpecialisation())
                .thenReturn(List.of(drAlpha, drBeta, drGamma));
        when(sessionRepository.findEligibleSessionsForDoctors(anyCollection(), any(), anyCollection()))
                .thenReturn(List.of(physical, online));

        PublicDoctorSearchResponse byCardioFeeAsc = service.searchDoctors(
                null, "Cardiology", null, null, 0, 1, "fee_asc");

        assertEquals(2, byCardioFeeAsc.totalItems());
        assertEquals(2, byCardioFeeAsc.totalPages());
        assertTrue(byCardioFeeAsc.hasNext());
        assertFalse(byCardioFeeAsc.hasPrevious());
        assertEquals(1, byCardioFeeAsc.items().size());
        assertEquals("Dr. Beta Silva", byCardioFeeAsc.items().getFirst().displayName());

        PublicDoctorSearchResponse onlineOnly = service.searchDoctors(
                "beta", "1", "2026-12-11", "ONLINE", 0, 10, "name_asc");

        assertEquals(1, onlineOnly.totalItems());
        PublicSessionSummaryResponse onlineSummary = onlineOnly.items().getFirst().sessions().getFirst();
        assertEquals("ONLINE", onlineSummary.sessionType());
        assertNull(onlineSummary.roomNumber());
        assertNull(onlineSummary.roomLocation());
        assertEquals(11, onlineSummary.numbersRemaining());
        assertTrue(onlineSummary.bookingOpen());

        PublicDoctorSearchResponse physicalOnly = service.searchDoctors(
                "alpha", "Cardiology", "2026-12-11", "PHYSICAL", 0, 10, "name_asc");

        assertEquals(1, physicalOnly.totalItems());
        PublicSessionSummaryResponse physicalSummary = physicalOnly.items().getFirst().sessions().getFirst();
        assertEquals("PHYSICAL", physicalSummary.sessionType());
        assertEquals("C-204", physicalSummary.roomNumber());
        assertEquals("2nd Floor", physicalSummary.roomLocation());
        assertEquals(17, physicalSummary.numbersRemaining());
    }

    @Test
    void enforcesExactAsiaColomboBookingCutoffBoundariesForPhysicalAndOnline() throws Exception {
        Specialisation spec = createSpecialisation(1L, "Cardiology", true);
        Doctor doctor = createDoctor(10L, "Dr. Boundary", "SLMC-B", spec, new BigDecimal("4000.00"), true);
        Room room = createRoom(100L, "C-101", "Ground Floor", true);

        Session physicalAt10 = createSession(
                301L, doctor, room, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0), "PHYSICAL", 10, 10, 1, "OPEN");
        Session onlineAt10 = createSession(
                302L, doctor, null, LocalDate.of(2026, 12, 10),
                LocalTime.of(10, 0), LocalTime.of(12, 0), "ONLINE", 10, 10, 1, "OPEN");

        when(sessionRepository.findPublicSessionDetailById(301L)).thenReturn(Optional.of(physicalAt10));
        when(sessionRepository.findPublicSessionDetailById(302L)).thenReturn(Optional.of(onlineAt10));

        // 08:59:59+05:30 -> 1 second before PHYSICAL 1-hour cutoff (09:00) -> open
        assertTrue(service.getPublicSession(301L).bookingOpen());

        // Exactly 09:00:00+05:30 -> PHYSICAL cutoff reached -> closed, ONLINE still open (cutoff 09:30)
        PublicDiscoveryService atPhysicalCutoff = new PublicDiscoveryService(
                doctorRepository,
                sessionRepository,
                specialisationRepository,
                Clock.fixed(ZonedDateTime.of(2026, 12, 10, 9, 0, 0, 0, COLOMBO).toInstant(), COLOMBO));
        assertFalse(atPhysicalCutoff.getPublicSession(301L).bookingOpen());
        assertTrue(atPhysicalCutoff.getPublicSession(302L).bookingOpen());

        // Exactly 09:30:00+05:30 -> ONLINE 30-min cutoff reached -> closed
        PublicDiscoveryService atOnlineCutoff = new PublicDiscoveryService(
                doctorRepository,
                sessionRepository,
                specialisationRepository,
                Clock.fixed(ZonedDateTime.of(2026, 12, 10, 9, 30, 0, 0, COLOMBO).toInstant(), COLOMBO));
        assertFalse(atOnlineCutoff.getPublicSession(302L).bookingOpen());
    }

    @Test
    void excludesClosedInactiveMissingRoomAndOverlappingSessions() throws Exception {
        Specialisation spec = createSpecialisation(1L, "Cardiology", true);
        Doctor doctor = createDoctor(10L, "Dr. Clean", "SLMC-C", spec, new BigDecimal("4000.00"), true);
        Room activeRoom = createRoom(100L, "C-101", "Ground", true);
        Room inactiveRoom = createRoom(101L, "C-999", "Closed Wing", false);

        Session validMorning = createSession(
                401L, doctor, activeRoom, LocalDate.of(2026, 12, 11),
                LocalTime.of(9, 0), LocalTime.of(11, 0), "PHYSICAL", 15, 10, 1, "OPEN");
        Session overlappingMorning = createSession(
                402L, doctor, activeRoom, LocalDate.of(2026, 12, 11),
                LocalTime.of(10, 0), LocalTime.of(12, 0), "PHYSICAL", 15, 10, 1, "OPEN");
        Session cancelled = createSession(
                403L, doctor, activeRoom, LocalDate.of(2026, 12, 12),
                LocalTime.of(9, 0), LocalTime.of(11, 0), "PHYSICAL", 15, 10, 1, "CANCELLED");
        Session inactiveRoomPhysical = createSession(
                404L, doctor, inactiveRoom, LocalDate.of(2026, 12, 13),
                LocalTime.of(9, 0), LocalTime.of(11, 0), "PHYSICAL", 15, 10, 1, "OPEN");

        when(doctorRepository.findAllActiveWithActiveSpecialisation()).thenReturn(List.of(doctor));
        when(sessionRepository.findEligibleSessionsForDoctors(anyCollection(), any(), anyCollection()))
                .thenReturn(List.of(validMorning, overlappingMorning, cancelled, inactiveRoomPhysical));

        PublicDoctorSearchResponse response = service.searchDoctors(
                null, null, null, null, 0, 10, "name_asc");

        assertEquals(1, response.items().size());
        assertEquals(1, response.items().getFirst().sessions().size());
        assertEquals(401L, response.items().getFirst().sessions().getFirst().id());
    }

    @Test
    void rejectsSessionDetailForInactiveDoctorOrClosedSession() throws Exception {
        Specialisation spec = createSpecialisation(1L, "Cardiology", true);
        Doctor inactiveDoctor = createDoctor(10L, "Dr. Inactive", "SLMC-I", spec, new BigDecimal("3000.00"), false);
        Doctor activeDoctor = createDoctor(11L, "Dr. Active", "SLMC-A", spec, new BigDecimal("3000.00"), true);

        Session inactiveDoctorSession = createSession(
                501L, inactiveDoctor, null, LocalDate.of(2026, 12, 12),
                LocalTime.of(10, 0), LocalTime.of(12, 0), "ONLINE", 10, 10, 1, "OPEN");
        Session completedSession = createSession(
                502L, activeDoctor, null, LocalDate.of(2026, 12, 12),
                LocalTime.of(10, 0), LocalTime.of(12, 0), "ONLINE", 10, 10, 1, "COMPLETED");

        when(sessionRepository.findPublicSessionDetailById(501L))
                .thenReturn(Optional.of(inactiveDoctorSession));
        when(sessionRepository.findPublicSessionDetailById(502L))
                .thenReturn(Optional.of(completedSession));

        assertThrows(
                PublicDiscoveryService.SessionNotFoundException.class,
                () -> service.getPublicSession(501L));
        assertThrows(
                PublicDiscoveryService.SessionNotFoundException.class,
                () -> service.getPublicSession(502L));
    }

    @Test
    void rejectsInvalidFilterParametersAndPaginationBounds() {
        assertThrows(
                PublicDiscoveryService.InvalidDiscoveryFilterException.class,
                () -> service.searchDoctors(null, null, "2026-02-30", null, 0, 10, null));
        assertThrows(
                PublicDiscoveryService.InvalidDiscoveryFilterException.class,
                () -> service.searchDoctors(null, null, null, "HYBRID", 0, 10, null));
        assertThrows(
                PublicDiscoveryService.InvalidDiscoveryFilterException.class,
                () -> service.searchDoctors(null, null, null, null, -1, 10, null));
        assertThrows(
                PublicDiscoveryService.InvalidDiscoveryFilterException.class,
                () -> service.searchDoctors(null, null, null, null, 0, 51, null));
        assertThrows(
                PublicDiscoveryService.InvalidDiscoveryFilterException.class,
                () -> service.searchDoctors(null, null, null, null, 0, 10, "password_asc"));
    }

    @Test
    void returnsZeroNumbersRemainingAndClosedBookingWhenSessionIsFull() throws Exception {
        Specialisation spec = createSpecialisation(1L, "Cardiology", true);
        Doctor doctor = createDoctor(10L, "Dr. Full", "SLMC-F", spec, new BigDecimal("3500.00"), true);
        Session fullOnline = createSession(
                601L, doctor, null, LocalDate.of(2026, 12, 12),
                LocalTime.of(18, 0), LocalTime.of(20, 0), "ONLINE", 10, 10, 11, "OPEN");

        when(sessionRepository.findPublicSessionDetailById(601L)).thenReturn(Optional.of(fullOnline));

        PublicSessionDetailResponse detail = service.getPublicSession(601L);

        assertEquals(0, detail.numbersRemaining());
        assertFalse(detail.bookingOpen());
        assertNull(detail.roomNumber());
    }

    private static Specialisation createSpecialisation(Long id, String name, boolean active) throws Exception {
        Specialisation spec = new Specialisation();
        setId(spec, id);
        spec.setName(name);
        spec.setDescription(name + " description");
        spec.setActive(active);
        return spec;
    }

    private static Room createRoom(Long id, String number, String location, boolean active) throws Exception {
        Room room = new Room();
        setId(room, id);
        room.setRoomNumber(number);
        room.setLocation(location);
        room.setActive(active);
        return room;
    }

    private static Doctor createDoctor(
            Long id,
            String displayName,
            String slmcNumber,
            Specialisation specialisation,
            BigDecimal fee,
            boolean active) throws Exception {
        Doctor doctor = new Doctor();
        setId(doctor, id);
        doctor.setDisplayName(displayName);
        doctor.setSlmcNumber(slmcNumber);
        doctor.setSpecialisation(specialisation);
        doctor.setQualifications("MBBS, MD");
        doctor.setConsultationFee(fee);
        doctor.setBio("Fictional bio");
        doctor.setActive(active);
        return doctor;
    }

    private static Session createSession(
            Long id,
            Doctor doctor,
            Room room,
            LocalDate date,
            LocalTime start,
            LocalTime end,
            String type,
            int maxPatients,
            int minutesPerPatient,
            int nextAppointmentNumber,
            String status) throws Exception {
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
        session.setFee(doctor.getConsultationFee());
        session.setDelayMinutes(0);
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
