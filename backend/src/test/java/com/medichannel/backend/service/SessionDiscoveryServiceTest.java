package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionDiscoveryResponse;
import com.medichannel.backend.repository.SessionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class SessionDiscoveryServiceTest {

    @Mock
    private SessionRepository sessionRepository;

    @Test
    void productionConstructorCanBeSelectedBySpring() {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext()) {
            context.registerBean(SessionRepository.class, () -> sessionRepository);
            context.register(SessionDiscoveryService.class);
            context.refresh();

            assertNotNull(context.getBean(SessionDiscoveryService.class));
        }
    }

    @Test
    void searchesOnlySessionsStillBookableAtTheColomboCutoffs() {
        Clock clock = Clock.fixed(
                Instant.parse("2026-12-04T05:00:00Z"), ZoneOffset.UTC);
        SessionDiscoveryService service = new SessionDiscoveryService(sessionRepository, clock);
        PageRequest pageable = PageRequest.of(1, 10);
        SessionRepository.BookableSessionProjection session = new BookableSession(
                73L,
                LocalDate.of(2026, 12, 8),
                LocalTime.of(12, 0),
                LocalTime.of(14, 0),
                "PHYSICAL",
                "OPEN",
                10,
                15,
                new BigDecimal("2500.00"),
                5,
                91L,
                "Dr Example",
                "General Medicine",
                12L,
                "Consultation Room 1",
                "Colombo",
                4);
        Page<SessionRepository.BookableSessionProjection> page =
                new PageImpl<>(List.of(session), pageable, 11);
        when(sessionRepository.findBookableSessions(
                eq(91L),
                eq(3L),
                eq(LocalDate.of(2026, 12, 8)),
                eq("PHYSICAL"),
                eq(LocalDateTime.of(2026, 12, 4, 11, 30)),
                eq(LocalDateTime.of(2026, 12, 4, 11, 0)),
                eq(pageable)))
                .thenReturn(page);

        PageResponse<SessionDiscoveryResponse> response = service.findBookableSessions(
                91L, 3L, LocalDate.of(2026, 12, 8), "PHYSICAL", 1, 10);

        assertEquals(11, response.totalElements());
        assertEquals(1, response.page());
        assertEquals(4, response.content().getFirst().availableAppointments());
        assertEquals("Dr Example", response.content().getFirst().doctorName());
        assertEquals("Consultation Room 1", response.content().getFirst().roomNumber());
        verify(sessionRepository).findBookableSessions(
                91L,
                3L,
                LocalDate.of(2026, 12, 8),
                "PHYSICAL",
                LocalDateTime.of(2026, 12, 4, 11, 30),
                LocalDateTime.of(2026, 12, 4, 11, 0),
                pageable);
    }

    private record BookableSession(
            Long getSessionId,
            LocalDate getSessionDate,
            LocalTime getStartTime,
            LocalTime getEndTime,
            String getSessionType,
            String getSessionStatus,
            Integer getMaxPatients,
            Integer getMinutesPerPatient,
            BigDecimal getFee,
            Integer getDelayMinutes,
            Long getDoctorId,
            String getDoctorName,
            String getSpecialisationName,
            Long getRoomId,
            String getRoomNumber,
            String getRoomLocation,
            Integer getAvailableAppointments)
            implements SessionRepository.BookableSessionProjection {
    }
}
