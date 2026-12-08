package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerNotificationPageResponse;
import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerNotificationService {

    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 50;

    private static final String CUSTOMER_ROLE = "CUSTOMER";

    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;

    public CustomerNotificationService(
            UserRepository userRepository,
            NotificationRepository notificationRepository) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
    }

    @Transactional(readOnly = true)
    public CustomerNotificationPageResponse listMyNotifications(
            Long authenticatedUserId,
            int page,
            int size,
            boolean unreadOnly) {
        requireActiveCustomer(authenticatedUserId);

        if (page < 0) {
            throw new InvalidNotificationQueryException("Page index must be zero or positive");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidNotificationQueryException(
                    "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        PageRequest pageable = PageRequest.of(page, size);
        Page<Notification> notificationPage = unreadOnly
                ? notificationRepository.findByUserIdAndReadFalseOrderByCreatedAtDescIdDesc(
                        authenticatedUserId, pageable)
                : notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(
                        authenticatedUserId, pageable);

        long unreadCount = notificationRepository.countByUserIdAndReadFalse(authenticatedUserId);
        List<CustomerNotificationResponse> items = notificationPage.getContent().stream()
                .map(CustomerNotificationService::toResponse)
                .toList();

        return new CustomerNotificationPageResponse(
                items,
                notificationPage.getNumber(),
                notificationPage.getSize(),
                notificationPage.getTotalElements(),
                notificationPage.getTotalPages(),
                notificationPage.hasNext(),
                notificationPage.hasPrevious(),
                unreadCount);
    }

    @Transactional
    public CustomerNotificationResponse markAsRead(Long authenticatedUserId, Long notificationId) {
        requireActiveCustomer(authenticatedUserId);

        if (notificationId == null || notificationId <= 0) {
            throw new NotificationNotFoundException();
        }

        Notification notification = notificationRepository.findByIdWithUser(notificationId)
                .orElseThrow(NotificationNotFoundException::new);

        if (!Objects.equals(notification.getUser().getId(), authenticatedUserId)) {
            throw new AccessDeniedException("Access denied");
        }

        if (!notification.isRead()) {
            notification.setRead(true);
            notification = notificationRepository.saveAndFlush(notification);
        }

        return toResponse(notification);
    }

    private User requireActiveCustomer(Long authenticatedUserId) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!user.isActive() || !CUSTOMER_ROLE.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }
        return user;
    }

    private static CustomerNotificationResponse toResponse(Notification notification) {
        return new CustomerNotificationResponse(
                notification.getId(),
                notification.getNotificationType(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt());
    }

    public static final class NotificationNotFoundException extends RuntimeException {

        public NotificationNotFoundException() {
            super("Notification was not found");
        }
    }

    public static final class InvalidNotificationQueryException extends RuntimeException {

        public InvalidNotificationQueryException(String message) {
            super(message);
        }
    }
}
