package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.DoctorLoadReportItem;
import com.medichannel.backend.dto.ManagerDailyRevenueReportResponse;
import com.medichannel.backend.dto.ManagerDoctorLoadReportResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.PaymentRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ManagerReportServiceTest {

    // 20:00Z on Dec 10 is 01:30+05:30 on Dec 11 in Asia/Colombo.
    private static final Clock COLOMBO_NEXT_DAY_CLOCK =
            Clock.fixed(Instant.parse("2026-12-10T20:00:00Z"), ZoneOffset.UTC);

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private SessionRepository sessionRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private SpecialisationRepository specialisationRepository;

    private ManagerReportService service;

    @BeforeEach
    void setUp() {
        service = new ManagerReportService(
                paymentRepository,
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                COLOMBO_NEXT_DAY_CLOCK);
    }

    @Test
    void getDailyRevenueUsesColomboDefaultRangeAggregatesTotalsAndRejectsInvalidDates() {
        LocalDate expectedTo = LocalDate.of(2026, 12, 11);
        LocalDate expectedFrom = LocalDate.of(2026, 12, 5);

        PaymentRepository.DailyRevenueAggregationProjection dayOne = revenueRow(
                LocalDate.of(2026, 12, 10), 3L,
                new BigDecimal("9500"), new BigDecimal("6000"), new BigDecimal("3500"));
        PaymentRepository.DailyRevenueAggregationProjection dayTwo = revenueRow(
                LocalDate.of(2026, 12, 11), 2L,
                new BigDecimal("7000.5"), new BigDecimal("3500.5"), new BigDecimal("3500"));

        when(paymentRepository.findDailyRevenueBetween(expectedFrom, expectedTo))
                .thenReturn(List.of(dayOne, dayTwo));

        ManagerDailyRevenueReportResponse report = service.getDailyRevenue(null, null);

        assertEquals(expectedFrom, report.fromDate());
        assertEquals(expectedTo, report.toDate());
        assertEquals(5L, report.totalPaidAppointments());
        assertEquals(new BigDecimal("16500.50"), report.totalRevenue());
        assertEquals(new BigDecimal("9500.50"), report.totalCashRevenue());
        assertEquals(new BigDecimal("7000.00"), report.totalCardRevenue());
        assertEquals(2, report.dailyBreakdown().size());

        InvalidRequestException inverted = assertThrows(
                InvalidRequestException.class,
                () -> service.getDailyRevenue(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 10)));
        assertEquals("From date must not be after to date", inverted.getFieldErrors().get("fromDate"));
    }

    @Test
    void getDoctorLoadComputesHalfUpUtilizationZeroCapacitySafetyAndOmitsPatientData() {
        LocalDate from = LocalDate.of(2026, 12, 5);
        LocalDate to = LocalDate.of(2026, 12, 11);

        Session s1 = new Session();
        ReflectionTestUtils.setField(s1, "id", 101L);
        s1.setDoctorId(12L);
        s1.setMaxPatients(7);

        Session s2 = new Session();
        ReflectionTestUtils.setField(s2, "id", 102L);
        s2.setDoctorId(13L);
        s2.setMaxPatients(0);

        Doctor docOne = new Doctor();
        ReflectionTestUtils.setField(docOne, "id", 12L);
        docOne.setSpecialisationId(2L);
        docOne.setDisplayName("Dr Kavinda");

        Doctor docTwo = new Doctor();
        ReflectionTestUtils.setField(docTwo, "id", 13L);
        docTwo.setSpecialisationId(2L);
        docTwo.setDisplayName("Dr Amaya");

        Specialisation spec = new Specialisation();
        ReflectionTestUtils.setField(spec, "id", 2L);
        spec.setName("Cardiology");

        when(sessionRepository.findNonCancelledSessionsInRange(from, to, false, 0L))
                .thenReturn(List.of(s1, s2));
        when(sessionRepository.findAppointmentLoadCountsBySessionIds(Set.of(101L, 102L)))
                .thenReturn(List.of(loadCounts(101L, 3L, 2L, 1L)));
        when(doctorRepository.findAllById(Set.of(12L, 13L))).thenReturn(List.of(docOne, docTwo));
        when(specialisationRepository.findAllById(Set.of(2L))).thenReturn(List.of(spec));

        ManagerDoctorLoadReportResponse report = service.getDoctorLoad(from, to, null);

        assertEquals(2, report.items().size());
        DoctorLoadReportItem first = report.items().get(0);
        assertEquals(12L, first.doctorId());
        assertEquals("Dr Kavinda", first.doctorName());
        assertEquals("Cardiology", first.specialisationName());
        assertEquals(1L, first.sessionCount());
        assertEquals(7L, first.totalCapacity());
        assertEquals(3L, first.bookedCount());
        assertEquals(2L, first.completedCount());
        assertEquals(1L, first.noShowCount());
        // 3 / 7 * 100 = 42.8571... -> 42.86
        assertEquals(new BigDecimal("42.86"), first.utilizationPercentage());

        DoctorLoadReportItem zeroCap = report.items().get(1);
        assertEquals(13L, zeroCap.doctorId());
        assertEquals(new BigDecimal("0.00"), zeroCap.utilizationPercentage());
    }

    private static PaymentRepository.DailyRevenueAggregationProjection revenueRow(
            LocalDate date,
            long count,
            BigDecimal total,
            BigDecimal cash,
            BigDecimal card) {
        return new PaymentRepository.DailyRevenueAggregationProjection() {
            @Override
            public LocalDate getReportDate() {
                return date;
            }

            @Override
            public Long getPaidAppointmentsCount() {
                return count;
            }

            @Override
            public BigDecimal getTotalRevenue() {
                return total;
            }

            @Override
            public BigDecimal getCashRevenue() {
                return cash;
            }

            @Override
            public BigDecimal getCardRevenue() {
                return card;
            }
        };
    }

    private static SessionRepository.SessionAppointmentLoadProjection loadCounts(
            Long sessionId,
            long booked,
            long completed,
            long noShow) {
        return new SessionRepository.SessionAppointmentLoadProjection() {
            @Override
            public Long getSessionId() {
                return sessionId;
            }

            @Override
            public Long getBookedCount() {
                return booked;
            }

            @Override
            public Long getActiveCount() {
                return 0L;
            }

            @Override
            public Long getCompletedCount() {
                return completed;
            }

            @Override
            public Long getNoShowCount() {
                return noShow;
            }
        };
    }
}
