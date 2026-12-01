package com.medichannel.backend.repository;

import com.medichannel.backend.entity.ClinicSession;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClinicSessionRepository extends JpaRepository<ClinicSession, Long> {

    /**
     * Loads a session and locks its row until the surrounding transaction
     * ends, so simultaneous bookings for the same session run one at a time.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ClinicSession s where s.id = :id")
    Optional<ClinicSession> findByIdForBooking(@Param("id") Long id);

    Page<ClinicSession> findByDoctorIdOrderBySessionDateAscStartTimeAscIdAsc(
            Long doctorId, Pageable pageable);

    Optional<ClinicSession> findByIdAndDoctorId(Long id, Long doctorId);
}
