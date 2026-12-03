package com.medichannel.backend.repository;

import com.medichannel.backend.entity.StaffActivationCode;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StaffActivationCodeRepository
        extends JpaRepository<StaffActivationCode, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select code from StaffActivationCode code
            where code.userId = :userId
              and code.consumedAt is null
              and code.revokedAt is null
            """)
    Optional<StaffActivationCode> findOutstandingForUpdateByUserId(
            @Param("userId") Long userId);
}
