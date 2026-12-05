package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Doctor;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    @Query("""
            SELECT d FROM Doctor d
            JOIN FETCH d.specialisation s
            WHERE d.active = true AND s.active = true
            """)
    List<Doctor> findAllActiveWithActiveSpecialisation();
}
