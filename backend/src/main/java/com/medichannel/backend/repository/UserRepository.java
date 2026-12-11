package com.medichannel.backend.repository;

import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.User;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("select user.accountStatus from User user where user.id = :userId")
    Optional<AccountStatus> findAccountStatusById(@Param("userId") Long userId);

    @Query("select user.accountStatus from User user where user.emailHmac = :emailHmac")
    Optional<AccountStatus> findAccountStatusByEmailHmac(
            @Param("emailHmac") String emailHmac);

    @Transactional(readOnly = true)
    @Query("""
            select new com.medichannel.backend.repository.AuthenticatedUserView(
                user.role,
                user.accountStatus,
                user.mustChangePassword,
                user.locked,
                user.lockedUntil
            )
            from User user
            where user.id = :userId
            """)
    Optional<AuthenticatedUserView> findAuthenticationViewById(
            @Param("userId") Long userId);

    Optional<User> findByEmailHmac(String emailHmac);

    Page<User> findByRoleIn(Collection<String> roles, Pageable pageable);

    Page<User> findByRoleInAndAccountStatus(
            Collection<String> roles,
            AccountStatus accountStatus,
            Pageable pageable);

    boolean existsByRole(String role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.emailHmac = :emailHmac")
    Optional<User> findByEmailHmacForUpdate(@Param("emailHmac") String emailHmac);

    // AD-02 (proposed — pending TL-01 approval): ADMIN account listing and lifecycle.
    Page<User> findByRole(String role, Pageable pageable);

    // `active` was replaced by accountStatus in 1271476; "inactive" means any status other than ACTIVE.
    Page<User> findByAccountStatus(AccountStatus accountStatus, Pageable pageable);

    Page<User> findByAccountStatusNot(AccountStatus accountStatus, Pageable pageable);

    Page<User> findByRoleAndAccountStatus(String role, AccountStatus accountStatus, Pageable pageable);

    Page<User> findByRoleAndAccountStatusNot(String role, AccountStatus accountStatus, Pageable pageable);

    long countByRoleAndAccountStatus(String role, AccountStatus accountStatus);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.id = :userId")
    Optional<User> findByIdForUpdate(@Param("userId") Long userId);

    @Query("""
            select user
            from User user
            where user.role = 'DOCTOR'
              and user.accountStatus in :statuses
              and not exists (
                  select 1
                  from Doctor doctor
                  where doctor.userId = user.id
              )
            order by user.id asc
            """)
    List<User> findEligibleDoctorUsers(@Param("statuses") Collection<AccountStatus> statuses);
}
