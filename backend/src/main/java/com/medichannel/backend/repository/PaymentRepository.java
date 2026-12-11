package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Payment;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByAppointmentId(Long appointmentId);

    List<Payment> findByAppointmentIdIn(Collection<Long> appointmentIds);

    boolean existsByAppointmentId(Long appointmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select payment from Payment payment where payment.appointmentId = :appointmentId")
    Optional<Payment> findByAppointmentIdForUpdate(
            @Param("appointmentId") Long appointmentId);

    @Query(value = """
            SELECT CAST(COALESCE(CAST(timezone('Asia/Colombo', p.paid_at) AS date), s.session_date) AS date) AS "reportDate",
                   COUNT(*) AS "paidAppointmentsCount",
                   COALESCE(SUM(p.amount), 0) AS "totalRevenue",
                   COALESCE(SUM(CASE WHEN UPPER(p.payment_method) = 'CASH' THEN p.amount ELSE 0 END), 0) AS "cashRevenue",
                   COALESCE(SUM(CASE WHEN UPPER(p.payment_method) = 'CARD' THEN p.amount ELSE 0 END), 0) AS "cardRevenue"
            FROM public.payments p
            JOIN public.appointments a ON a.id = p.appointment_id
            JOIN public.sessions s ON s.id = a.session_id
            WHERE p.payment_status = 'paid'
              AND a.status <> 'CANCELLED'
              AND s.status <> 'CANCELLED'
              AND CAST(COALESCE(CAST(timezone('Asia/Colombo', p.paid_at) AS date), s.session_date) AS date) >= :fromDate
              AND CAST(COALESCE(CAST(timezone('Asia/Colombo', p.paid_at) AS date), s.session_date) AS date) <= :toDate
            GROUP BY CAST(COALESCE(CAST(timezone('Asia/Colombo', p.paid_at) AS date), s.session_date) AS date)
            ORDER BY "reportDate" ASC
            """, nativeQuery = true)
    List<DailyRevenueAggregationProjection> findDailyRevenueBetween(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    interface DailyRevenueAggregationProjection {

        LocalDate getReportDate();

        Long getPaidAppointmentsCount();

        BigDecimal getTotalRevenue();

        BigDecimal getCashRevenue();

        BigDecimal getCardRevenue();
    }
}
