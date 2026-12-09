package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Specialisation;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpecialisationRepository extends JpaRepository<Specialisation, Long> {

    List<Specialisation> findByActiveTrueOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    @Query("""
            select specialisation
            from Specialisation specialisation
            where (:activeFilter = false or specialisation.active = :activeValue)
              and (:searchFilter = false
                   or lower(specialisation.name) like :searchPattern
                   or lower(coalesce(specialisation.description, '')) like :searchPattern)
            order by lower(specialisation.name) asc, specialisation.id asc
            """)
    Page<Specialisation> findFiltered(
            @Param("activeFilter") boolean activeFilter,
            @Param("activeValue") boolean activeValue,
            @Param("searchFilter") boolean searchFilter,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);
}
