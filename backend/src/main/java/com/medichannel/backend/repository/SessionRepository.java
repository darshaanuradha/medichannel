package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Session;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionRepository extends JpaRepository<Session, Long> {

    List<Session> findByDoctorIdInAndSessionDateGreaterThanEqualAndStatusInOrderBySessionDateAscStartTimeAsc(
            Collection<Long> doctorIds,
            LocalDate sessionDate,
            Collection<String> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select session from Session session where session.id = :sessionId")
    Optional<Session> findByIdForUpdate(@Param("sessionId") Long sessionId);

    Page<Session> findByDoctorIdOrderBySessionDateAscStartTimeAscIdAsc(Long doctorId, Pageable pageable);

    Page<Session> findByDoctorIdOrderBySessionDateDescStartTimeDescIdDesc(Long doctorId, Pageable pageable);

    Optional<Session> findByIdAndDoctorId(Long id, Long doctorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select session from Session session where session.id = :id and session.doctorId = :doctorId")
    Optional<Session> findByIdAndDoctorIdForUpdate(
            @Param("id") Long id,
            @Param("doctorId") Long doctorId);

    @Query("""
            select session
            from Session session
            where (:dateFilter = false or session.sessionDate = :sessionDate)
              and (:doctorFilter = false or session.doctorId = :doctorId)
              and (:roomFilter = false or session.roomId = :roomId)
              and (:statusFilter = false or session.status = :status)
            order by session.sessionDate asc, session.startTime asc, session.id asc
            """)
    Page<Session> findManagerSessions(
            @Param("dateFilter") boolean dateFilter,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("doctorFilter") boolean doctorFilter,
            @Param("doctorId") long doctorId,
            @Param("roomFilter") boolean roomFilter,
            @Param("roomId") long roomId,
            @Param("statusFilter") boolean statusFilter,
            @Param("status") String status,
            Pageable pageable);

    @Query("""
            select count(session) > 0
            from Session session
            where session.doctorId = :doctorId
              and session.sessionDate = :sessionDate
              and session.status <> 'CANCELLED'
              and session.startTime < :endTime
              and session.endTime > :startTime
            """)
    boolean existsDoctorOverlap(
            @Param("doctorId") Long doctorId,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime);

    @Query("""
            select count(session) > 0
            from Session session
            where session.doctorId = :doctorId
              and session.sessionDate = :sessionDate
              and session.id <> :excludeSessionId
              and session.status <> 'CANCELLED'
              and session.startTime < :endTime
              and session.endTime > :startTime
            """)
    boolean existsDoctorOverlapExcludingSession(
            @Param("doctorId") Long doctorId,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime,
            @Param("excludeSessionId") Long excludeSessionId);

    @Query("""
            select count(session) > 0
            from Session session
            where session.roomId = :roomId
              and session.sessionDate = :sessionDate
              and session.status <> 'CANCELLED'
              and session.startTime < :endTime
              and session.endTime > :startTime
            """)
    boolean existsRoomOverlap(
            @Param("roomId") Long roomId,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime);

    @Query("""
            select count(session) > 0
            from Session session
            where session.roomId = :roomId
              and session.sessionDate = :sessionDate
              and session.id <> :excludeSessionId
              and session.status <> 'CANCELLED'
              and session.startTime < :endTime
              and session.endTime > :startTime
            """)
    boolean existsRoomOverlapExcludingSession(
            @Param("roomId") Long roomId,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime,
            @Param("excludeSessionId") Long excludeSessionId);

    @Query(value = """
            SELECT s.id AS "sessionId",
                   s.session_date AS "sessionDate",
                   s.start_time AS "startTime",
                   s.end_time AS "endTime",
                   s.session_type AS "sessionType",
                   s.status AS "sessionStatus",
                   s.max_patients AS "maxPatients",
                   s.minutes_per_patient AS "minutesPerPatient",
                   s.fee AS "fee",
                   s.delay_minutes AS "delayMinutes",
                   d.id AS "doctorId",
                   d.display_name AS "doctorName",
                   sp.name AS "specialisationName",
                   s.room_id AS "roomId",
                   r.room_number AS "roomNumber",
                   r.location AS "roomLocation",
                   s.max_patients - COALESCE(
                       (SELECT MAX(a.appointment_number)
                        FROM public.appointments a
                        WHERE a.session_id = s.id),
                       0
                   ) AS "availableAppointments"
            FROM public.sessions s
            JOIN public.doctors d ON d.id = s.doctor_id
            JOIN public.specialisations sp ON sp.id = d.specialisation_id
            LEFT JOIN public.rooms r ON r.id = s.room_id
            WHERE s.status IN ('OPEN', 'SCHEDULED')
              AND d.active = TRUE
              AND sp.active = TRUE
              AND (s.session_type = 'ONLINE' OR r.active = TRUE)
              AND (
                    (s.session_type = 'PHYSICAL'
                     AND s.session_date + s.start_time > :physicalCutoff)
                    OR
                    (s.session_type = 'ONLINE'
                     AND s.session_date + s.start_time > :onlineCutoff)
              )
              AND (CAST(:doctorId AS bigint) IS NULL OR d.id = :doctorId)
              AND (CAST(:specialisationId AS bigint) IS NULL
                   OR sp.id = :specialisationId)
              AND (CAST(:sessionDate AS date) IS NULL
                   OR s.session_date = :sessionDate)
              AND (CAST(:sessionType AS varchar) IS NULL
                   OR s.session_type = :sessionType)
              AND COALESCE(
                    (SELECT MAX(a.appointment_number)
                     FROM public.appointments a
                     WHERE a.session_id = s.id),
                    0
              ) < s.max_patients
            ORDER BY s.session_date, s.start_time, d.display_name, s.id
            """,
            countQuery = """
            SELECT COUNT(*)
            FROM public.sessions s
            JOIN public.doctors d ON d.id = s.doctor_id
            JOIN public.specialisations sp ON sp.id = d.specialisation_id
            LEFT JOIN public.rooms r ON r.id = s.room_id
            WHERE s.status IN ('OPEN', 'SCHEDULED')
              AND d.active = TRUE
              AND sp.active = TRUE
              AND (s.session_type = 'ONLINE' OR r.active = TRUE)
              AND (
                    (s.session_type = 'PHYSICAL'
                     AND s.session_date + s.start_time > :physicalCutoff)
                    OR
                    (s.session_type = 'ONLINE'
                     AND s.session_date + s.start_time > :onlineCutoff)
              )
              AND (CAST(:doctorId AS bigint) IS NULL OR d.id = :doctorId)
              AND (CAST(:specialisationId AS bigint) IS NULL
                   OR sp.id = :specialisationId)
              AND (CAST(:sessionDate AS date) IS NULL
                   OR s.session_date = :sessionDate)
              AND (CAST(:sessionType AS varchar) IS NULL
                   OR s.session_type = :sessionType)
              AND COALESCE(
                    (SELECT MAX(a.appointment_number)
                     FROM public.appointments a
                     WHERE a.session_id = s.id),
                    0
              ) < s.max_patients
            """,
            nativeQuery = true)
    Page<BookableSessionProjection> findBookableSessions(
            @Param("doctorId") Long doctorId,
            @Param("specialisationId") Long specialisationId,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("sessionType") String sessionType,
            @Param("physicalCutoff") LocalDateTime physicalCutoff,
            @Param("onlineCutoff") LocalDateTime onlineCutoff,
            Pageable pageable);

    @Query(value = """
            SELECT s.id AS "sessionId",
                   s.session_date AS "sessionDate",
                   s.start_time AS "startTime",
                   s.end_time AS "endTime",
                   s.session_type AS "sessionType",
                   s.status AS "sessionStatus",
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
            FROM public.sessions s
            JOIN public.doctors d ON d.id = s.doctor_id
            JOIN public.specialisations sp ON sp.id = d.specialisation_id
            LEFT JOIN public.rooms r ON r.id = s.room_id
            WHERE s.id = :sessionId
            """,
            nativeQuery = true)
    Optional<SessionDetailsProjection> findDetailsById(
            @Param("sessionId") Long sessionId);

    @Query("""
            select session
            from Session session
            where session.status <> 'CANCELLED'
              and session.sessionDate >= :fromDate
              and session.sessionDate <= :toDate
              and (:doctorFilter = false or session.doctorId = :doctorId)
            order by session.doctorId asc, session.sessionDate asc, session.startTime asc, session.id asc
            """)
    List<Session> findNonCancelledSessionsInRange(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("doctorFilter") boolean doctorFilter,
            @Param("doctorId") long doctorId);

    @Query(value = """
            SELECT a.session_id AS "sessionId",
                   COUNT(*) FILTER (WHERE a.status <> 'CANCELLED') AS "bookedCount",
                   COUNT(*) FILTER (WHERE a.status IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION')) AS "activeCount",
                   COUNT(*) FILTER (WHERE a.status = 'COMPLETED') AS "completedCount",
                   COUNT(*) FILTER (WHERE a.status = 'NO_SHOW') AS "noShowCount"
            FROM public.appointments a
            WHERE a.session_id IN (:sessionIds)
            GROUP BY a.session_id
            """, nativeQuery = true)
    List<SessionAppointmentLoadProjection> findAppointmentLoadCountsBySessionIds(
            @Param("sessionIds") Collection<Long> sessionIds);

    interface SessionAppointmentLoadProjection {

        Long getSessionId();

        Long getBookedCount();

        Long getActiveCount();

        Long getCompletedCount();

        Long getNoShowCount();
    }

    @Query(value = """
            SELECT s.session_type AS "sessionType",
                   COUNT(DISTINCT s.id) AS "sessionCount",
                   COUNT(a.id) AS "bookingCount"
            FROM public.sessions s
            LEFT JOIN public.appointments a
                   ON a.session_id = s.id
                  AND a.status <> 'CANCELLED'
            WHERE s.status <> 'CANCELLED'
              AND s.session_date >= :fromDate
              AND s.session_date <= :toDate
            GROUP BY s.session_type
            ORDER BY s.session_type ASC
            """, nativeQuery = true)
    List<SessionModeSplitProjection> findModeSplitBetween(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    interface SessionModeSplitProjection {

        String getSessionType();

        Long getSessionCount();

        Long getBookingCount();
    }

    interface SessionDetailsProjection {

        Long getSessionId();

        LocalDate getSessionDate();

        LocalTime getStartTime();

        LocalTime getEndTime();

        String getSessionType();

        String getSessionStatus();

        Integer getMaxPatients();

        Integer getMinutesPerPatient();

        BigDecimal getFee();

        Integer getDelayMinutes();

        Long getDoctorId();

        String getDoctorName();

        String getSpecialisationName();

        Long getRoomId();

        String getRoomNumber();

        String getRoomLocation();
    }

    interface BookableSessionProjection extends SessionDetailsProjection {

        Integer getAvailableAppointments();
    }
}
