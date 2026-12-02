package com.medichannel.backend.repository;

import com.medichannel.backend.entity.User;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailHmac(String emailHmac);

    boolean existsByRole(String role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.emailHmac = :emailHmac")
    Optional<User> findByEmailHmacForUpdate(@Param("emailHmac") String emailHmac);

    // AD-02 (proposed — pending TL-01 approval): ADMIN account listing and lifecycle.
    Page<User> findByRole(String role, Pageable pageable);

    Page<User> findByActive(boolean active, Pageable pageable);

    Page<User> findByRoleAndActive(String role, boolean active, Pageable pageable);

    long countByRoleAndActive(String role, boolean active);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);
}
