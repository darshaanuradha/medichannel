package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Feedback;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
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

    @Query(value = """
            SELECT d.id AS "doctorId",
                   d.display_name AS "doctorName",
                   sp.name AS "specialisationName",
                   COUNT(f.id) AS "approvedReviewCount",
                   COALESCE(SUM(f.rating), 0) AS "ratingSum"
            FROM public.doctors d
            JOIN public.specialisations sp ON sp.id = d.specialisation_id
            LEFT JOIN public.feedback f
                   ON f.doctor_id = d.id
                  AND f.status = 'approved'
                  AND CAST(timezone('Asia/Colombo', f.created_at) AS date) >= :fromDate
                  AND CAST(timezone('Asia/Colombo', f.created_at) AS date) <= :toDate
            WHERE d.active = TRUE
               OR f.id IS NOT NULL
            GROUP BY d.id, d.display_name, sp.name
            ORDER BY "approvedReviewCount" DESC, d.display_name ASC, d.id ASC
            """, nativeQuery = true)
    List<DoctorApprovedRatingProjection> findApprovedDoctorRatingsBetween(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    interface DoctorApprovedRatingProjection {

        Long getDoctorId();

        String getDoctorName();

        String getSpecialisationName();

        Long getApprovedReviewCount();

        Long getRatingSum();
    }
}
