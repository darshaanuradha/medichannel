package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Appointment;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByPatientIdAndSessionIdAndStatusIn(
            Long patientId,
            Long sessionId,
            Collection<String> statuses);

    Optional<Appointment> findByIdAndPatientUserId(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.id = :appointmentId
              AND a.patient.user.id = :userId
            """)
    Optional<Appointment> findByIdAndPatientUserIdForUpdate(
            @Param("appointmentId") Long appointmentId,
            @Param("userId") Long userId);

    @Query("""
            SELECT a FROM Appointment a
            JOIN FETCH a.session s
            JOIN FETCH s.doctor d
            JOIN FETCH d.specialisation sp
            LEFT JOIN FETCH s.room r
            WHERE a.patient.user.id = :userId
            ORDER BY a.bookedAt DESC
            """)
    List<Appointment> findAllDetailedByPatientUserId(@Param("userId") Long userId);

    @Query("""
            SELECT a FROM Appointment a
            JOIN FETCH a.session s
            JOIN FETCH s.doctor d
            JOIN FETCH d.specialisation sp
            LEFT JOIN FETCH s.room r
            WHERE a.id = :appointmentId
              AND a.patient.user.id = :userId
            """)
    Optional<Appointment> findDetailedByIdAndPatientUserId(
            @Param("appointmentId") Long appointmentId,
            @Param("userId") Long userId);

    @Query("""
            SELECT a FROM Appointment a
            JOIN FETCH a.patient p
            JOIN FETCH p.user pu
            JOIN FETCH a.session s
            JOIN FETCH s.doctor d
            JOIN FETCH d.user du
            JOIN FETCH d.specialisation sp
            WHERE a.id = :appointmentId
            """)
    Optional<Appointment> findConsultationParticipantsByAppointmentId(
            @Param("appointmentId") Long appointmentId);

    @Query("""
            SELECT COUNT(a) FROM Appointment a
            WHERE a.session.id = :sessionId
              AND a.status IN :waitingStatuses
              AND a.appointmentNumber > :afterNumber
              AND a.appointmentNumber < :beforeNumber
            """)
    long countWaitingPatientsBetween(
            @Param("sessionId") Long sessionId,
            @Param("waitingStatuses") Collection<String> waitingStatuses,
            @Param("afterNumber") int afterNumber,
            @Param("beforeNumber") int beforeNumber);

    @Query("""
            SELECT a FROM Appointment a
            JOIN FETCH a.patient p
            JOIN FETCH p.user pu
            JOIN FETCH a.session s
            JOIN FETCH s.doctor d
            WHERE s.id = :sessionId
              AND a.status IN :statuses
            ORDER BY a.appointmentNumber ASC
            """)
    List<Appointment> findBySessionIdAndStatusInWithRecipients(
            @Param("sessionId") Long sessionId,
            @Param("statuses") Collection<String> statuses);
}

