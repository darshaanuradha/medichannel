package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.PublicDoctorSearchResponse;
import com.medichannel.backend.dto.PublicNoticeResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Notice;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.NoticeRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PublicDiscoveryServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-04T03:00:00Z"), ZoneId.of("Asia/Colombo"));

    @Mock
    private DoctorRepository doctorRepository;
    @Mock
    private SessionRepository sessionRepository;
    @Mock
    private SpecialisationRepository specialisationRepository;
    @Mock
    private RoomRepository roomRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private NoticeRepository noticeRepository;

    private PublicDiscoveryService service;

    @BeforeEach
    void setUp() {
        service = new PublicDiscoveryService(
                doctorRepository,
                sessionRepository,
                specialisationRepository,
                roomRepository,
                appointmentRepository,
                noticeRepository,
                CLOCK);
    }

    @Test
    void searchDoctorsFiltersByDoctorNameAndComputesRemainingNumbersFromAppointments() {
        Specialisation spec = mock(Specialisation.class);
        when(spec.getId()).thenReturn(1L);
        when(spec.getName()).thenReturn("Cardiology");

        Doctor doctor = mock(Doctor.class);
        when(doctor.getId()).thenReturn(10L);
        when(doctor.getDisplayName()).thenReturn("Dr. Anura Perera");
        when(doctor.getSlmcNumber()).thenReturn("SLMC-1001");
        when(doctor.getSpecialisationId()).thenReturn(1L);
        when(doctor.getConsultationFee()).thenReturn(new BigDecimal("3000.00"));

        Session session = new Session();
        session.setId(55L);
        session.setDoctorId(10L);
        session.setSessionDate(LocalDate.of(2026, 12, 10));
        session.setStartTime(LocalTime.of(15, 0));
        session.setEndTime(LocalTime.of(17, 0));
        session.setSessionType("ONLINE");
        session.setStatus("OPEN");
        session.setMaxPatients(12);
        session.setMinutesPerPatient(10);
        session.setDelayMinutes(0);
        session.setFee(new BigDecimal("3000.00"));

        AppointmentRepository.SessionHighestNumberProjection countRow =
                mock(AppointmentRepository.SessionHighestNumberProjection.class);
        when(countRow.getSessionId()).thenReturn(55L);
        when(countRow.getHighestAppointmentNumber()).thenReturn(5);

        when(specialisationRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(spec));
        when(doctorRepository.findByActiveTrue()).thenReturn(List.of(doctor));
        when(roomRepository.findByActiveTrue()).thenReturn(List.of(new Room()));
        when(sessionRepository
                .findByDoctorIdInAndSessionDateGreaterThanEqualAndStatusInOrderBySessionDateAscStartTimeAsc(
                        any(), any(), any()))
                .thenReturn(List.of(session));
        when(appointmentRepository.findHighestAppointmentNumbersBySessionIds(List.of(55L)))
                .thenReturn(List.of(countRow));

        PublicDoctorSearchResponse result = service.searchDoctors(
                "Perera", null, null, "ONLINE", 0, 10, "name_asc");

        assertEquals(1, result.items().size());
        assertEquals("Dr. Anura Perera", result.items().get(0).displayName());
        assertEquals(7, result.items().get(0).sessions().get(0).numbersRemaining());
        assertTrue(result.items().get(0).sessions().get(0).bookingOpen());
    }

    @Test
    void searchDoctorsMatchesMultiTokenPrefixAndSlmcQueries() {
        Specialisation spec = mock(Specialisation.class);
        when(spec.getId()).thenReturn(1L);
        when(spec.getName()).thenReturn("Cardiology");

        Doctor doctor = mock(Doctor.class);
        when(doctor.getId()).thenReturn(10L);
        when(doctor.getDisplayName()).thenReturn("Dr. Anura Perera");
        when(doctor.getSlmcNumber()).thenReturn("SLMC-1001");
        when(doctor.getQualifications()).thenReturn("MBBS, MD");
        when(doctor.getSpecialisationId()).thenReturn(1L);
        when(doctor.getConsultationFee()).thenReturn(new BigDecimal("3000.00"));

        when(specialisationRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(spec));
        when(doctorRepository.findByActiveTrue()).thenReturn(List.of(doctor));
        when(roomRepository.findByActiveTrue()).thenReturn(List.of(new Room()));
        when(sessionRepository
                .findByDoctorIdInAndSessionDateGreaterThanEqualAndStatusInOrderBySessionDateAscStartTimeAsc(
                        any(), any(), any()))
                .thenReturn(List.of());

        PublicDoctorSearchResponse byTitleAndLastName = service.searchDoctors(
                "Dr. Perera", null, null, null, 0, 10, "name_asc");
        PublicDoctorSearchResponse bySlmc = service.searchDoctors(
                "SLMC 1001", null, null, null, 0, 10, "name_asc");
        PublicDoctorSearchResponse unmatched = service.searchDoctors(
                "Dr. Fernando", null, null, null, 0, 10, "name_asc");

        assertEquals(1, byTitleAndLastName.items().size());
        assertEquals(1, bySlmc.items().size());
        assertEquals(0, unmatched.items().size());
    }

    @Test
    void listPublishedNoticesReturnsPublishedRows() {
        Notice notice = new Notice();
        notice.setTitle("Holiday Clinic Hours");
        notice.setContent("OPD will operate from 8:00 AM to 4:00 PM.");
        notice.setPublished(true);
        notice.setPublishedAt(OffsetDateTime.parse("2026-12-01T08:00:00Z"));

        when(noticeRepository.findAllPublishedOrderByLatest()).thenReturn(List.of(notice));

        List<PublicNoticeResponse> notices = service.listPublishedNotices();
        assertEquals(1, notices.size());
        assertEquals("Holiday Clinic Hours", notices.get(0).title());
        assertFalse(notices.get(0).content().isBlank());
    }
}
