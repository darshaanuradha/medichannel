package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Appointment;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByPatientIdAndSessionIdAndStatusIn(
            Long patientId,
            Long sessionId,
            Collection<String> statuses);

    Page<Appointment> findBySessionIdOrderByAppointmentNumberAsc(Long sessionId, Pageable pageable);

    Optional<Appointment> findByIdAndSessionId(Long id, Long sessionId);

    /**
     * Next physical patients to call, lowest number first: only ARRIVED patients
     * (including late arrivals below the current number) per BR-08.
     */
    @Query("""
            select a from Appointment a
            where a.sessionId = :sessionId
              and a.status = 'ARRIVED'
            order by a.appointmentNumber asc
            """)
    List<Appointment> findNextArrived(
            @Param("sessionId") Long sessionId,
            Pageable pageable);

    /**
     * Next online patients to call, lowest number above the current number first:
     * online appointments skip ARRIVED and transition BOOKED -> IN_CONSULTATION per BR-08.
     */
    @Query("""
            select a from Appointment a
            where a.sessionId = :sessionId
              and a.status = 'BOOKED'
              and a.appointmentNumber > :afterNumber
            order by a.appointmentNumber asc
            """)
    List<Appointment> findNextBookedForOnline(
            @Param("sessionId") Long sessionId,
            @Param("afterNumber") int afterNumber,
            Pageable pageable);

    Optional<Appointment> findFirstBySessionIdAndAppointmentNumber(Long sessionId, int appointmentNumber);

    List<Appointment> findBySessionIdAndAppointmentNumberGreaterThanAndStatusInOrderByAppointmentNumberAsc(
            Long sessionId,
            int appointmentNumber,
            Collection<String> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select appointment
            from Appointment appointment
            where appointment.id = :appointmentId
              and appointment.patientId = :patientId
            """)
    Optional<Appointment> findByIdAndPatientIdForUpdate(
            @Param("appointmentId") Long appointmentId,
            @Param("patientId") Long patientId);

    Optional<Appointment> findByIdAndPatientId(Long id, Long patientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select appointment from Appointment appointment where appointment.id = :appointmentId")
    Optional<Appointment> findByIdForUpdate(
            @Param("appointmentId") Long appointmentId);

    @Query(
            value = """
                    select appointment
                    from Appointment appointment
                    join Session session on session.id = appointment.sessionId
                    where (:dateFilter = false or session.sessionDate = :sessionDate)
                      and (:sessionFilter = false or appointment.sessionId = :sessionId)
                      and (:statusFilter = false or appointment.status = :status)
                      and (:appointmentNumberFilter = false or appointment.appointmentNumber = :appointmentNumber)
                    order by session.sessionDate asc, session.startTime asc, appointment.appointmentNumber asc, appointment.id asc
                    """,
            countQuery = """
                    select count(appointment)
                    from Appointment appointment
                    join Session session on session.id = appointment.sessionId
                    where (:dateFilter = false or session.sessionDate = :sessionDate)
                      and (:sessionFilter = false or appointment.sessionId = :sessionId)
                      and (:statusFilter = false or appointment.status = :status)
                      and (:appointmentNumberFilter = false or appointment.appointmentNumber = :appointmentNumber)
                    """)
    Page<Appointment> findManagerAppointments(
            @Param("dateFilter") boolean dateFilter,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("sessionFilter") boolean sessionFilter,
            @Param("sessionId") long sessionId,
            @Param("statusFilter") boolean statusFilter,
            @Param("status") String status,
            @Param("appointmentNumberFilter") boolean appointmentNumberFilter,
            @Param("appointmentNumber") int appointmentNumber,
            Pageable pageable);

    @Query("""
            select coalesce(max(appointment.appointmentNumber), 0)
            from Appointment appointment
            where appointment.sessionId = :sessionId
            """)
    Integer findHighestAppointmentNumberForSession(
            @Param("sessionId") Long sessionId);

    @Query(value = """
            SELECT a.session_id AS "sessionId",
                   COALESCE(MAX(a.appointment_number), 0) AS "highestAppointmentNumber"
            FROM public.appointments a
            WHERE a.session_id IN (:sessionIds)
            GROUP BY a.session_id
            """, nativeQuery = true)
    List<SessionHighestNumberProjection> findHighestAppointmentNumbersBySessionIds(
            @Param("sessionIds") Collection<Long> sessionIds);

    interface SessionHighestNumberProjection {

        Long getSessionId();

        Integer getHighestAppointmentNumber();
    }

    List<Appointment> findBySessionIdAndStatusInOrderByAppointmentNumberAsc(
            Long sessionId,
            Collection<String> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select appointment
            from Appointment appointment
            where appointment.sessionId = :sessionId
              and appointment.status in :statuses
            order by appointment.appointmentNumber asc
            """)
    List<Appointment> findBySessionIdAndStatusInForUpdate(
            @Param("sessionId") Long sessionId,
            @Param("statuses") Collection<String> statuses);

    @Query("""
            select appointment.sessionId as sessionId, count(appointment) as bookedCount
            from Appointment appointment
            where appointment.sessionId in :sessionIds
              and appointment.status in ('BOOKED', 'ARRIVED', 'IN_CONSULTATION')
            group by appointment.sessionId
            """)
    List<SessionBookedCountProjection> countActiveBySessionIds(
            @Param("sessionIds") Collection<Long> sessionIds);

    interface SessionBookedCountProjection {

        Long getSessionId();

        Long getBookedCount();
    }
    @Query("""
            select count(appointment)
            from Appointment appointment
            where appointment.sessionId = :sessionId
              and appointment.appointmentNumber < :appointmentNumber
              and appointment.status in ('BOOKED', 'ARRIVED', 'IN_CONSULTATION')
            """)
    long countActiveAheadInSession(
            @Param("sessionId") Long sessionId,
            @Param("appointmentNumber") Integer appointmentNumber);

    @Query(value = """
            SELECT a.id AS "appointmentId",
                   a.appointment_number AS "appointmentNumber",
                   a.booking_reference AS "bookingReference",
                   a.reason_ciphertext AS "reasonCiphertext",
                   a.status AS "appointmentStatus",
                   a.payment_status AS "paymentStatus",
                   a.booked_at AS "bookedAt",
                   s.id AS "sessionId",
                   s.session_date AS "sessionDate",
                   s.start_time AS "startTime",
                   s.end_time AS "endTime",
                   s.session_type AS "sessionType",
                   s.status AS "sessionStatus",
                   s.current_appointment_number AS "currentAppointmentNumber",
                   (SELECT COUNT(*)
                    FROM public.appointments a2
                    WHERE a2.session_id = a.session_id
                      AND a2.appointment_number < a.appointment_number
                      AND a2.status IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION')) AS "patientsAhead",
                   s.max_patients AS "maxPatients",
                   s.minutes_per_patient AS "minutesPerPatient",
                   s.fee AS "fee",
                   s.delay_minutes AS "delayMinutes",
                   d.id AS "doctorId",
                   d.display_name AS "doctorName",
                   sp.name AS "specialisationName",
                   s.room_id AS "roomId",
                   r.room_number AS "roomNumber",
                   r.location AS "roomLocation"
            FROM public.appointments a
            JOIN public.sessions s ON s.id = a.session_id
            JOIN public.doctors d ON d.id = s.doctor_id
            JOIN public.specialisations sp ON sp.id = d.specialisation_id
            LEFT JOIN public.rooms r ON r.id = s.room_id
            WHERE a.patient_id = :patientId
            ORDER BY a.booked_at DESC, a.id DESC
            """,
            countQuery = """
            SELECT COUNT(*)
            FROM public.appointments a
            WHERE a.patient_id = :patientId
            """,
            nativeQuery = true)
    Page<AppointmentHistoryProjection> findByPatientIdOrderByBookedAtDescIdDesc(
            @Param("patientId") Long patientId,
            Pageable pageable);

    @Query(value = """
            SELECT a.id AS "appointmentId",
                   a.session_id AS "sessionId",
                   a.patient_id AS "patientId",
                   a.appointment_number AS "appointmentNumber",
                   a.status AS "appointmentStatus",
                   s.session_type AS "sessionType"
            FROM public.appointments a
            JOIN public.sessions s ON s.id = a.session_id
            WHERE s.id = :sessionId
              AND s.doctor_id = :doctorId
            ORDER BY a.appointment_number, a.id
            """,
            countQuery = """
            SELECT COUNT(*)
            FROM public.appointments a
            JOIN public.sessions s ON s.id = a.session_id
            WHERE s.id = :sessionId
              AND s.doctor_id = :doctorId
            """,
            nativeQuery = true)
    Page<DoctorQueueProjection> findDoctorQueue(
            @Param("sessionId") Long sessionId,
            @Param("doctorId") Long doctorId,
            Pageable pageable);

    interface AppointmentHistoryProjection
            extends SessionRepository.SessionDetailsProjection {

        Long getAppointmentId();

        Integer getAppointmentNumber();

        String getBookingReference();

        String getReasonCiphertext();

        String getAppointmentStatus();

        String getPaymentStatus();

        OffsetDateTime getBookedAt();

        Integer getCurrentAppointmentNumber();

        Integer getPatientsAhead();
    }

    interface DoctorQueueProjection {

        Long getAppointmentId();

        Long getSessionId();

        Long getPatientId();

        Integer getAppointmentNumber();

        String getAppointmentStatus();

        String getSessionType();
    }

    @Query(value = """
            SELECT s.session_date AS "reportDate",
                   COUNT(*) AS "totalAppointments",
                   COUNT(*) FILTER (WHERE a.status = 'COMPLETED') AS "completedCount",
                   COUNT(*) FILTER (WHERE a.status = 'CANCELLED') AS "cancelledCount",
                   COUNT(*) FILTER (WHERE a.status = 'NO_SHOW') AS "noShowCount"
            FROM public.appointments a
            JOIN public.sessions s ON s.id = a.session_id
            WHERE s.session_date >= :fromDate
              AND s.session_date <= :toDate
            GROUP BY s.session_date
            ORDER BY s.session_date ASC
            """, nativeQuery = true)
    List<DailyAppointmentAggregationProjection> findDailyAppointmentCountsBetween(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    interface DailyAppointmentAggregationProjection {

        LocalDate getReportDate();

        Long getTotalAppointments();

        Long getCompletedCount();

        Long getCancelledCount();

        Long getNoShowCount();
    }

    @Query(value = """
            SELECT d.id AS "doctorId",
                   d.display_name AS "doctorName",
                   sp.name AS "specialisationName",
                   COUNT(a.id) FILTER (WHERE a.status <> 'CANCELLED') AS "appointmentCount",
                   COUNT(a.id) FILTER (WHERE a.status = 'COMPLETED') AS "completedCount",
                   COALESCE(SUM(CASE WHEN p.payment_status = 'paid' THEN p.amount ELSE 0 END), 0) AS "revenue"
            FROM public.doctors d
            JOIN public.specialisations sp ON sp.id = d.specialisation_id
            JOIN public.sessions s ON s.doctor_id = d.id
            LEFT JOIN public.appointments a ON a.session_id = s.id
            LEFT JOIN public.payments p ON p.appointment_id = a.id
            WHERE s.status <> 'CANCELLED'
              AND s.session_date >= :fromDate
              AND s.session_date <= :toDate
            GROUP BY d.id, d.display_name, sp.name
            ORDER BY "completedCount" DESC, "appointmentCount" DESC, "revenue" DESC, d.display_name ASC, d.id ASC
            """, nativeQuery = true)
    List<TopDoctorAggregationProjection> findTopDoctorMetricsBetween(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    interface TopDoctorAggregationProjection {

        Long getDoctorId();

        String getDoctorName();

        String getSpecialisationName();

        Long getAppointmentCount();

        Long getCompletedCount();

        BigDecimal getRevenue();
    }
}
