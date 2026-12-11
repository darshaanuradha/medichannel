package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Doctor;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    Optional<Doctor> findByUserIdAndActiveTrue(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select doctor from Doctor doctor where doctor.id = :doctorId")
    Optional<Doctor> findByIdForUpdate(@Param("doctorId") Long doctorId);

    Optional<Doctor> findByUserId(Long userId);

    List<Doctor> findByUserIdIn(java.util.Collection<Long> userIds);

    List<Doctor> findByActiveTrue();

    boolean existsByUserId(Long userId);

    boolean existsBySlmcNumberIgnoreCase(String slmcNumber);

    boolean existsBySlmcNumberIgnoreCaseAndIdNot(String slmcNumber, Long id);

    @Query("""
            select doctor
            from Doctor doctor
            where (:activeFilter = false or doctor.active = :activeValue)
              and (:specFilter = false or doctor.specialisationId = :specialisationId)
              and (:searchFilter = false
                   or lower(doctor.displayName) like :searchPattern escape '\\'
                   or lower(doctor.slmcNumber) like :searchPattern escape '\\')
            order by lower(doctor.displayName) asc, doctor.id asc
            """)
    Page<Doctor> findFiltered(
            @Param("activeFilter") boolean activeFilter,
            @Param("activeValue") boolean activeValue,
            @Param("specFilter") boolean specFilter,
            @Param("specialisationId") long specialisationId,
            @Param("searchFilter") boolean searchFilter,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);
}
