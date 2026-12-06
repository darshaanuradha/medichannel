package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Specialisation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpecialisationRepository extends JpaRepository<Specialisation, Long> {

    List<Specialisation> findByActiveTrueOrderByNameAsc();
}
