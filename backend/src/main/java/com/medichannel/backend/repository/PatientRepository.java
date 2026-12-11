package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Patient;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    Optional<Patient> findByNicHmac(String nicHmac);

    Optional<Patient> findByUserId(Long userId);

    java.util.List<Patient> findByUserIdIn(java.util.Collection<Long> userIds);
}
