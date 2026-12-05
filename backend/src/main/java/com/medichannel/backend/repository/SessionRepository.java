package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Session;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionRepository extends JpaRepository<Session, Long> {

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
