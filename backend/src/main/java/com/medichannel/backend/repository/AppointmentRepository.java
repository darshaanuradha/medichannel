package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Appointment;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByPatientIdAndSessionIdAndStatusIn(
            Long patientId, Long sessionId, Collection<String> statuses);

    Page<Appointment> findBySessionIdOrderByAppointmentNumberAsc(Long sessionId, Pageable pageable);

    Optional<Appointment> findByIdAndSessionId(Long id, Long sessionId);

    Optional<Appointment> findFirstBySessionIdAndStatusInAndAppointmentNumberGreaterThanOrderByAppointmentNumberAsc(
            Long sessionId, Collection<String> statuses, int appointmentNumber);

    Optional<Appointment> findFirstBySessionIdAndAppointmentNumber(Long sessionId, int appointmentNumber);
}
