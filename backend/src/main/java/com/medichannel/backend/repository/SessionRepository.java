package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Session;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionRepository extends JpaRepository<Session, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Session s WHERE s.id = :sessionId")
    Optional<Session> findByIdForUpdate(@Param("sessionId") Long sessionId);

    @Query("""
            SELECT s FROM Session s
            JOIN FETCH s.doctor d
            JOIN FETCH d.specialisation sp
            LEFT JOIN FETCH s.room r
            WHERE d.id IN :doctorIds
              AND s.sessionDate >= :fromDate
              AND s.status IN :statuses
            ORDER BY s.sessionDate ASC, s.startTime ASC
            """)
    List<Session> findEligibleSessionsForDoctors(
            @Param("doctorIds") Collection<Long> doctorIds,
            @Param("fromDate") LocalDate fromDate,
            @Param("statuses") Collection<String> statuses);

    @Query("""
            SELECT s FROM Session s
            JOIN FETCH s.doctor d
            JOIN FETCH d.specialisation sp
            LEFT JOIN FETCH s.room r
            WHERE s.id = :sessionId
            """)
    Optional<Session> findPublicSessionDetailById(@Param("sessionId") Long sessionId);
}
