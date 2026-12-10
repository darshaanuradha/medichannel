package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Feedback;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeedbackRepository extends JpaRepository<Feedback, Long> {

    Optional<Feedback> findByAppointmentId(Long appointmentId);

    boolean existsByAppointmentId(Long appointmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select feedback from Feedback feedback where feedback.id = :feedbackId")
    Optional<Feedback> findByIdForUpdate(@Param("feedbackId") Long feedbackId);

    @Query("""
            select feedback
            from Feedback feedback
            where (:statusFilter = false or feedback.status = :status)
              and (:doctorFilter = false or feedback.doctorId = :doctorId)
            order by feedback.createdAt desc, feedback.id desc
            """)
    Page<Feedback> findManagerFeedback(
            @Param("statusFilter") boolean statusFilter,
            @Param("status") String status,
            @Param("doctorFilter") boolean doctorFilter,
            @Param("doctorId") long doctorId,
            Pageable pageable);

    @Query("""
            select feedback
            from Feedback feedback
            where feedback.status = 'approved'
              and (:doctorFilter = false or feedback.doctorId = :doctorId)
            order by feedback.createdAt desc, feedback.id desc
            """)
    Page<Feedback> findApprovedFeedback(
            @Param("doctorFilter") boolean doctorFilter,
            @Param("doctorId") long doctorId,
            Pageable pageable);
}
