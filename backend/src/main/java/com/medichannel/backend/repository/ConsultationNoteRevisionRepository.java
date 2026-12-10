package com.medichannel.backend.repository;

import com.medichannel.backend.entity.ConsultationNoteRevision;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsultationNoteRevisionRepository extends JpaRepository<ConsultationNoteRevision, Long> {

    /** Newest first. */
    List<ConsultationNoteRevision> findByAppointmentIdOrderByEditedAtDescIdDesc(Long appointmentId, Pageable pageable);
}
