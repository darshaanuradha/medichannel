package com.medichannel.backend.service;

import com.medichannel.backend.dto.DailyRevenueDayItem;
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
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager service for non-clinical operational revenue and utilization reports (MN-04).
 */
@Service
public class ManagerReportService {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final int DEFAULT_RANGE_DAYS_MINUS_ONE = 6;
    private static final long MAX_RANGE_DAYS = 366L;
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    private final PaymentRepository paymentRepository;
    private final SessionRepository sessionRepository;
    private final DoctorRepository doctorRepository;
    private final SpecialisationRepository specialisationRepository;
    private final Clock clock;

    @Autowired
    public ManagerReportService(
            PaymentRepository paymentRepository,
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository) {
        this(
                paymentRepository,
                sessionRepository,
                doctorRepository,
                specialisationRepository,
                Clock.systemUTC());
    }

    ManagerReportService(
            PaymentRepository paymentRepository,
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            Clock clock) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public ManagerDailyRevenueReportResponse getDailyRevenue(LocalDate fromDate, LocalDate toDate) {
        DateRange range = resolveAndValidateDateRange(fromDate, toDate);

        List<DailyRevenueDayItem> dailyBreakdown = paymentRepository
                .findDailyRevenueBetween(range.fromDate(), range.toDate())
                .stream()
                .map(row -> new DailyRevenueDayItem(
                        row.getReportDate(),
                        row.getPaidAppointmentsCount() != null ? row.getPaidAppointmentsCount() : 0L,
                        scaleCurrency(row.getTotalRevenue()),
                        scaleCurrency(row.getCashRevenue()),
                        scaleCurrency(row.getCardRevenue())))
                .toList();

        long totalPaidAppointments = 0L;
        BigDecimal totalRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalCashRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalCardRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (DailyRevenueDayItem item : dailyBreakdown) {
            totalPaidAppointments += item.paidAppointmentsCount();
            totalRevenue = totalRevenue.add(item.totalRevenue());
            totalCashRevenue = totalCashRevenue.add(item.cashRevenue());
            totalCardRevenue = totalCardRevenue.add(item.cardRevenue());
        }

        return new ManagerDailyRevenueReportResponse(
                range.fromDate(),
                range.toDate(),
                totalPaidAppointments,
                totalRevenue,
                totalCashRevenue,
                totalCardRevenue,
                dailyBreakdown);
    }

    @Transactional(readOnly = true)
    public ManagerDoctorLoadReportResponse getDoctorLoad(
            LocalDate fromDate,
            LocalDate toDate,
            Long doctorId) {
        if (doctorId != null && doctorId <= 0) {
            throw new InvalidRequestException(
                    "Doctor ID must be positive",
                    Map.of("doctorId", "Doctor ID must be positive"));
        }

        DateRange range = resolveAndValidateDateRange(fromDate, toDate);
        List<Session> sessions = sessionRepository.findNonCancelledSessionsInRange(
                range.fromDate(),
                range.toDate(),
                doctorId != null,
                doctorId != null ? doctorId : 0L);

        if (sessions.isEmpty()) {
            return new ManagerDoctorLoadReportResponse(range.fromDate(), range.toDate(), List.of());
        }

        Set<Long> sessionIds = sessions.stream()
                .map(Session::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> doctorIds = sessions.stream()
                .map(Session::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, SessionRepository.SessionAppointmentLoadProjection> countsBySessionId =
                sessionIds.isEmpty()
                        ? Map.of()
                        : sessionRepository.findAppointmentLoadCountsBySessionIds(sessionIds).stream()
                                .collect(Collectors.toMap(
                                        SessionRepository.SessionAppointmentLoadProjection::getSessionId,
                                        Function.identity()));

        Map<Long, Doctor> doctorsById = doctorIds.isEmpty()
                ? Map.of()
                : doctorRepository.findAllById(doctorIds).stream()
                        .collect(Collectors.toMap(Doctor::getId, Function.identity()));

        Set<Long> specIds = doctorsById.values().stream()
                .map(Doctor::getSpecialisationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> specNamesById = specIds.isEmpty()
                ? Map.of()
                : specialisationRepository.findAllById(specIds).stream()
                        .collect(Collectors.toMap(Specialisation::getId, Specialisation::getName));

        Map<Long, DoctorLoadAccumulator> accumulatorsByDoctorId = new LinkedHashMap<>();
        for (Session session : sessions) {
            if (session.getDoctorId() == null) {
                continue;
            }
            DoctorLoadAccumulator accumulator = accumulatorsByDoctorId.computeIfAbsent(
                    session.getDoctorId(),
                    ignored -> new DoctorLoadAccumulator());
            accumulator.sessionCount++;
            accumulator.totalCapacity += session.getMaxPatients() != null
                    ? session.getMaxPatients().longValue()
                    : 0L;

            SessionRepository.SessionAppointmentLoadProjection counts = countsBySessionId.get(session.getId());
            if (counts != null) {
                accumulator.bookedCount += counts.getBookedCount() != null ? counts.getBookedCount() : 0L;
                accumulator.completedCount += counts.getCompletedCount() != null ? counts.getCompletedCount() : 0L;
                accumulator.noShowCount += counts.getNoShowCount() != null ? counts.getNoShowCount() : 0L;
            }
        }

        List<DoctorLoadReportItem> items = accumulatorsByDoctorId.entrySet().stream()
                .map(entry -> {
                    Long entryDoctorId = entry.getKey();
                    DoctorLoadAccumulator accumulator = entry.getValue();
                    Doctor doctor = doctorsById.get(entryDoctorId);
                    String doctorName = doctor != null ? doctor.getDisplayName() : "";
                    String specName = doctor != null && doctor.getSpecialisationId() != null
                            ? specNamesById.getOrDefault(doctor.getSpecialisationId(), "")
                            : "";
                    BigDecimal utilizationPercentage = accumulator.totalCapacity <= 0L
                            ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                            : BigDecimal.valueOf(accumulator.bookedCount)
                                    .multiply(ONE_HUNDRED)
                                    .divide(BigDecimal.valueOf(accumulator.totalCapacity), 2, RoundingMode.HALF_UP);

                    return new DoctorLoadReportItem(
                            entryDoctorId,
                            doctorName,
                            specName,
                            accumulator.sessionCount,
                            accumulator.totalCapacity,
                            accumulator.bookedCount,
                            accumulator.completedCount,
                            accumulator.noShowCount,
                            utilizationPercentage);
                })
                .sorted(Comparator
                        .comparing(DoctorLoadReportItem::utilizationPercentage, Comparator.reverseOrder())
                        .thenComparing(DoctorLoadReportItem::doctorName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(DoctorLoadReportItem::doctorId))
                .toList();

        return new ManagerDoctorLoadReportResponse(range.fromDate(), range.toDate(), items);
    }

    private DateRange resolveAndValidateDateRange(LocalDate fromDate, LocalDate toDate) {
        LocalDate resolvedToDate = toDate != null ? toDate : LocalDate.now(clock.withZone(COLOMBO));
        LocalDate resolvedFromDate = fromDate != null
                ? fromDate
                : resolvedToDate.minusDays(DEFAULT_RANGE_DAYS_MINUS_ONE);
        validateDateRange(resolvedFromDate, resolvedToDate);
        return new DateRange(resolvedFromDate, resolvedToDate);
    }

    private static void validateDateRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate.isAfter(toDate)) {
            throw new InvalidRequestException(
                    "From date must not be after to date",
                    Map.of("fromDate", "From date must not be after to date"));
        }
        long inclusiveDays = ChronoUnit.DAYS.between(fromDate, toDate) + 1L;
        if (inclusiveDays > MAX_RANGE_DAYS) {
            throw new InvalidRequestException(
                    "Date range must not exceed 366 days",
                    Map.of("fromDate", "Date range must not exceed 366 days"));
        }
    }

    private static BigDecimal scaleCurrency(BigDecimal amount) {
        return (amount != null ? amount : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private record DateRange(LocalDate fromDate, LocalDate toDate) {
    }

    private static final class DoctorLoadAccumulator {
        private long sessionCount;
        private long totalCapacity;
        private long bookedCount;
        private long completedCount;
        private long noShowCount;
    }
}
