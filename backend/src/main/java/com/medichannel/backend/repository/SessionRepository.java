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
