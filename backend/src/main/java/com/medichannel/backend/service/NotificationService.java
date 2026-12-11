package com.medichannel.backend.service;

import com.medichannel.backend.dto.NotificationFeedResponse;
import com.medichannel.backend.dto.NotificationResponse;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.NotificationRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for authenticated user notification reads and acknowledgement state.
 */
@Service
public class NotificationService {

    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
    }

    @Transactional(readOnly = true)
    public NotificationFeedResponse listMyNotifications(
            Long userId,
            boolean unreadOnly,
            int page,
            int size) {
        if (userId == null || userId <= 0) {
            throw new InvalidRequestException("Invalid authenticated user");
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters");
        }

        Page<Notification> results = unreadOnly
                ? notificationRepository.findByUserIdAndReadFalseOrderByCreatedAtDescIdDesc(
                        userId, PageRequest.of(page, size))
                : notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(
                        userId, PageRequest.of(page, size));

        long unreadCount = notificationRepository.countByUserIdAndReadFalse(userId);
        List<NotificationResponse> items = results.getContent().stream()
                .map(NotificationService::toResponse)
                .toList();

        return new NotificationFeedResponse(
                items,
                results.getNumber(),
                results.getSize(),
                results.getTotalElements(),
                results.getTotalPages(),
                unreadCount);
    }

    @Transactional(readOnly = true)
    public long countUnread(Long userId) {
        if (userId == null || userId <= 0) {
            throw new InvalidRequestException("Invalid authenticated user");
        }
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public NotificationResponse markRead(Long userId, Long notificationId) {
        if (userId == null || userId <= 0 || notificationId == null || notificationId <= 0) {
            throw new InvalidRequestException("Invalid notification identifier");
        }
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification was not found"));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification = notificationRepository.saveAndFlush(notification);
        }
        return toResponse(notification);
    }

    @Transactional
    public int markAllRead(Long userId) {
        if (userId == null || userId <= 0) {
            throw new InvalidRequestException("Invalid authenticated user");
        }
        return notificationRepository.markAllReadByUserId(userId);
    }

    public static NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getNotificationType(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt());
    }
}
