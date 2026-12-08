package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Notification;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByUserIdOrderByCreatedAtDesc(Long userId);

    Page<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Page<Notification> findByUserIdAndReadFalseOrderByCreatedAtDescIdDesc(
            Long userId,
            Pageable pageable);

    long countByUserIdAndReadFalse(Long userId);

    Optional<Notification> findFirstByUserIdAndNotificationTypeAndMessage(
            Long userId,
            String notificationType,
            String message);

    @Query("""
            SELECT n FROM Notification n
            JOIN FETCH n.user u
            WHERE n.id = :notificationId
            """)
    Optional<Notification> findByIdWithUser(@Param("notificationId") Long notificationId);
}
