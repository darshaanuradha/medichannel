package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Feedback;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FeedbackRepository extends JpaRepository<Feedback, Long> {

    Optional<Feedback> findByAppointmentId(Long appointmentId);

    boolean existsByAppointmentId(Long appointmentId);
}
