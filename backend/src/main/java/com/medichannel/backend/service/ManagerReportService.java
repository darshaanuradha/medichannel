package com.medichannel.backend.service;

import com.medichannel.backend.dto.DailyRevenueDayItem;
import com.medichannel.backend.dto.ManagerDailyRevenueReportResponse;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.repository.PaymentRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    private final PaymentRepository paymentRepository;
    private final Clock clock;

    @Autowired
    public ManagerReportService(PaymentRepository paymentRepository) {
        this(paymentRepository, Clock.systemUTC());
    }

    ManagerReportService(PaymentRepository paymentRepository, Clock clock) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public ManagerDailyRevenueReportResponse getDailyRevenue(LocalDate fromDate, LocalDate toDate) {
        LocalDate resolvedToDate = toDate != null ? toDate : LocalDate.now(clock.withZone(COLOMBO));
        LocalDate resolvedFromDate = fromDate != null
                ? fromDate
                : resolvedToDate.minusDays(DEFAULT_RANGE_DAYS_MINUS_ONE);

        validateDateRange(resolvedFromDate, resolvedToDate);

        List<DailyRevenueDayItem> dailyBreakdown = paymentRepository
                .findDailyRevenueBetween(resolvedFromDate, resolvedToDate)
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
                resolvedFromDate,
                resolvedToDate,
                totalPaidAppointments,
                totalRevenue,
                totalCashRevenue,
                totalCardRevenue,
                dailyBreakdown);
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
}
