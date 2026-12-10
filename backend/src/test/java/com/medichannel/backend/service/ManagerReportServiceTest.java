package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.DoctorAverageRatingItem;
import com.medichannel.backend.dto.DoctorLoadReportItem;
import com.medichannel.backend.dto.ManagerDailyRevenueReportResponse;
import com.medichannel.backend.dto.ManagerDoctorLoadReportResponse;
import com.medichannel.backend.dto.ManagerOperationalSummaryReportResponse;
import com.medichannel.backend.dto.TopDoctorReportItem;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.FeedbackRepository;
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

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private FeedbackRepository feedbackRepository;

    private ManagerReportService service;

    @BeforeEach
    void setUp() {
        service = new ManagerReportService(
                paymentRepository,
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                appointmentRepository,
                feedbackRepository,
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

    @Test
    void getOperationalSummaryAggregatesAllFiveMetricsHandlesZeroDenominatorsAndSortsTies() {
        LocalDate expectedFrom = LocalDate.of(2026, 12, 5);
        LocalDate expectedTo = LocalDate.of(2026, 12, 11);

        when(appointmentRepository.findDailyAppointmentCountsBetween(expectedFrom, expectedTo))
                .thenReturn(List.of(
                        dailyApptRow(LocalDate.of(2026, 12, 10), 6L, 4L, 1L, 1L),
                        dailyApptRow(LocalDate.of(2026, 12, 11), 3L, 2L, 0L, 1L)));
        when(sessionRepository.findModeSplitBetween(expectedFrom, expectedTo))
                .thenReturn(List.of(
                        modeSplitRow("PHYSICAL", 3L, 6L),
                        modeSplitRow("ONLINE", 1L, 2L)));
        when(appointmentRepository.findTopDoctorMetricsBetween(expectedFrom, expectedTo))
                .thenReturn(List.of(
                        topDoctorRow(20L, "Dr Zane", "Dermatology", 4L, 3L, new BigDecimal("10500")),
                        topDoctorRow(15L, "Dr Amaya", "Cardiology", 4L, 3L, new BigDecimal("10500"))));
        when(feedbackRepository.findApprovedDoctorRatingsBetween(expectedFrom, expectedTo))
                .thenReturn(List.of(
                        ratingRow(15L, "Dr Amaya", "Cardiology", 3L, 14L),
                        ratingRow(20L, "Dr Zane", "Dermatology", 0L, 0L)));

        ManagerOperationalSummaryReportResponse summary = service.getOperationalSummary(null, null);

        assertEquals(expectedFrom, summary.fromDate());
        assertEquals(expectedTo, summary.toDate());
        assertEquals(2, summary.appointmentsPerDay().size());
        // Eligible = (6 - 1) + (3 - 0) = 8; No-shows = 2 -> 25.00%
        assertEquals(8L, summary.noShowRate().totalEligibleAppointments());
        assertEquals(2L, summary.noShowRate().noShowCount());
        assertEquals(new BigDecimal("25.00"), summary.noShowRate().noShowRatePercentage());
        // Sessions 3/4 = 75.00% vs 25.00%; Bookings 6/8 = 75.00% vs 25.00%
        assertEquals(new BigDecimal("75.00"), summary.modeSplit().physicalSessionPercentage());
        assertEquals(new BigDecimal("25.00"), summary.modeSplit().onlineBookingPercentage());

        // Tie on completed, appointments, revenue -> sorted alphabetically ("Dr Amaya" before "Dr Zane")
        List<TopDoctorReportItem> ranked = summary.topDoctors();
        assertEquals("Dr Amaya", ranked.get(0).doctorName());
        assertEquals("Dr Zane", ranked.get(1).doctorName());

        List<DoctorAverageRatingItem> ratings = summary.doctorRatings();
        // 14 / 3 = 4.666... -> 4.67; zero reviews -> 0.00
        assertEquals(new BigDecimal("4.67"), ratings.get(0).averageRating());
        assertEquals(new BigDecimal("0.00"), ratings.get(1).averageRating());
        assertEquals(0L, ratings.get(1).approvedReviewCount());

        // Zero-denominator empty case
        when(appointmentRepository.findDailyAppointmentCountsBetween(expectedFrom, expectedTo))
                .thenReturn(List.of());
        when(sessionRepository.findModeSplitBetween(expectedFrom, expectedTo))
                .thenReturn(List.of());
        when(appointmentRepository.findTopDoctorMetricsBetween(expectedFrom, expectedTo))
                .thenReturn(List.of());
        when(feedbackRepository.findApprovedDoctorRatingsBetween(expectedFrom, expectedTo))
                .thenReturn(List.of());

        ManagerOperationalSummaryReportResponse emptySummary = service.getOperationalSummary(null, null);
        assertEquals(new BigDecimal("0.00"), emptySummary.noShowRate().noShowRatePercentage());
        assertEquals(new BigDecimal("0.00"), emptySummary.modeSplit().physicalSessionPercentage());

        assertThrows(
                InvalidRequestException.class,
                () -> service.getOperationalSummary(
                        LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 10)));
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

    private static AppointmentRepository.DailyAppointmentAggregationProjection dailyApptRow(
            LocalDate date,
            long total,
            long completed,
            long cancelled,
            long noShow) {
        return new AppointmentRepository.DailyAppointmentAggregationProjection() {
            @Override
            public LocalDate getReportDate() {
                return date;
            }

            @Override
            public Long getTotalAppointments() {
                return total;
            }

            @Override
            public Long getCompletedCount() {
                return completed;
            }

            @Override
            public Long getCancelledCount() {
                return cancelled;
            }

            @Override
            public Long getNoShowCount() {
                return noShow;
            }
        };
    }

    private static SessionRepository.SessionModeSplitProjection modeSplitRow(
            String type,
            long sessionCount,
            long bookingCount) {
        return new SessionRepository.SessionModeSplitProjection() {
            @Override
            public String getSessionType() {
                return type;
            }

            @Override
            public Long getSessionCount() {
                return sessionCount;
            }

            @Override
            public Long getBookingCount() {
                return bookingCount;
            }
        };
    }

    private static AppointmentRepository.TopDoctorAggregationProjection topDoctorRow(
            Long doctorId,
            String doctorName,
            String specName,
            long appointmentCount,
            long completedCount,
            BigDecimal revenue) {
        return new AppointmentRepository.TopDoctorAggregationProjection() {
            @Override
            public Long getDoctorId() {
                return doctorId;
            }

            @Override
            public String getDoctorName() {
                return doctorName;
            }

            @Override
            public String getSpecialisationName() {
                return specName;
            }

            @Override
            public Long getAppointmentCount() {
                return appointmentCount;
            }

            @Override
            public Long getCompletedCount() {
                return completedCount;
            }

            @Override
            public BigDecimal getRevenue() {
                return revenue;
            }
        };
    }

    private static FeedbackRepository.DoctorApprovedRatingProjection ratingRow(
            Long doctorId,
            String doctorName,
            String specName,
            long count,
            long sum) {
        return new FeedbackRepository.DoctorApprovedRatingProjection() {
            @Override
            public Long getDoctorId() {
                return doctorId;
            }

            @Override
            public String getDoctorName() {
                return doctorName;
            }

            @Override
            public String getSpecialisationName() {
                return specName;
            }

            @Override
            public Long getApprovedReviewCount() {
                return count;
            }

            @Override
            public Long getRatingSum() {
                return sum;
            }
        };
    }
}
