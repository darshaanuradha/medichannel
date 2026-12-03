package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Appointment;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByPatientIdAndSessionIdAndStatusIn(
            Long patientId, Long sessionId, Collection<String> statuses);

    Page<Appointment> findBySessionIdOrderByAppointmentNumberAsc(Long sessionId, Pageable pageable);

    Optional<Appointment> findByIdAndSessionId(Long id, Long sessionId);

    /**
     * Next patients to call, lowest number first: every arrived patient (even one
     * below the current number, who arrived late), plus booked patients above the
     * current number.
     */
    @Query("""
            select a from Appointment a
            where a.sessionId = :sessionId
              and (a.status = 'arrived'
                   or (a.status = 'booked' and a.appointmentNumber > :afterNumber))
            order by a.appointmentNumber asc
            """)
    List<Appointment> findNextWaiting(
            @Param("sessionId") Long sessionId,
            @Param("afterNumber") int afterNumber,
            Pageable pageable);

    Optional<Appointment> findFirstBySessionIdAndAppointmentNumber(Long sessionId, int appointmentNumber);
}
