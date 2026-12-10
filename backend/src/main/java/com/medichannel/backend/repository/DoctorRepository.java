package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Doctor;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    Optional<Doctor> findByUserIdAndActiveTrue(Long userId);

    Optional<Doctor> findByUserId(Long userId);

    List<Doctor> findByActiveTrue();
}
