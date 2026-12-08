package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CustomerNotificationPageResponse;
import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

class CustomerNotificationServiceTest {

    private UserRepository userRepository;
    private NotificationRepository notificationRepository;
    private CustomerNotificationService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        notificationRepository = mock(NotificationRepository.class);
        service = new CustomerNotificationService(userRepository, notificationRepository);
    }

    @Test
    void returnsEmptyAndPaginatedNotificationsScopedToOwnerOnly() throws Exception {
        User owner = createUser(42L, "CUSTOMER", true);
        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));

        Page<Notification> emptyPage = new PageImpl<>(List.of(), PageRequest.of(0, 10), 0);
        when(notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(42L), any()))
                .thenReturn(emptyPage);
        when(notificationRepository.countByUserIdAndReadFalse(42L)).thenReturn(0L);

        CustomerNotificationPageResponse empty = service.listMyNotifications(42L, 0, 10, false);
        assertTrue(empty.items().isEmpty());
        assertEquals(0, empty.totalElements());
        assertEquals(0, empty.unreadCount());

        Notification n1 = createNotification(701L, owner, "APPOINTMENT_CALLED", "Your turn", false);
        Page<Notification> unreadPage = new PageImpl<>(List.of(n1), PageRequest.of(0, 5), 6);
        when(notificationRepository.findByUserIdAndReadFalseOrderByCreatedAtDescIdDesc(eq(42L), any()))
                .thenReturn(unreadPage);
        when(notificationRepository.countByUserIdAndReadFalse(42L)).thenReturn(6L);

        CustomerNotificationPageResponse unread = service.listMyNotifications(42L, 0, 5, true);
        assertEquals(1, unread.items().size());
        assertEquals(701L, unread.items().get(0).notificationId());
        assertFalse(unread.items().get(0).read());
        assertEquals(6L, unread.unreadCount());
        assertTrue(unread.hasNext());
        assertFalse(unread.hasPrevious());
    }

    @Test
    void rejectsInvalidPaginationParameters() throws Exception {
        User owner = createUser(42L, "CUSTOMER", true);
        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));

        assertThrows(
                CustomerNotificationService.InvalidNotificationQueryException.class,
                () -> service.listMyNotifications(42L, -1, 10, false));
        assertThrows(
                CustomerNotificationService.InvalidNotificationQueryException.class,
                () -> service.listMyNotifications(42L, 0, 0, false));
        assertThrows(
                CustomerNotificationService.InvalidNotificationQueryException.class,
                () -> service.listMyNotifications(42L, 0, 51, false));
    }

    @Test
    void markAsReadIsIdempotentForOwnerAndDeniesCrossUserOrStaffAccess() throws Exception {
        User owner = createUser(42L, "CUSTOMER", true);
        User otherCustomer = createUser(43L, "CUSTOMER", true);
        User manager = createUser(99L, "MANAGER", true);

        Notification unread = createNotification(701L, owner, "SESSION_DELAYED", "Delayed 15 min", false);

        when(userRepository.findById(42L)).thenReturn(Optional.of(owner));
        when(userRepository.findById(43L)).thenReturn(Optional.of(otherCustomer));
        when(userRepository.findById(99L)).thenReturn(Optional.of(manager));
        when(notificationRepository.findByIdWithUser(701L)).thenReturn(Optional.of(unread));
        when(notificationRepository.findByIdWithUser(999L)).thenReturn(Optional.empty());
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Cross-user and non-customer denied before any mutation
        assertThrows(AccessDeniedException.class, () -> service.markAsRead(43L, 701L));
        assertThrows(AccessDeniedException.class, () -> service.markAsRead(99L, 701L));
        assertFalse(unread.isRead());
        verify(notificationRepository, never()).saveAndFlush(any());

        // Missing ID returns not found
        assertThrows(
                CustomerNotificationService.NotificationNotFoundException.class,
                () -> service.markAsRead(42L, 999L));

        // Owner marks read once; second call is idempotent without redundant write
        CustomerNotificationResponse first = service.markAsRead(42L, 701L);
        assertTrue(first.read());
        CustomerNotificationResponse second = service.markAsRead(42L, 701L);
        assertTrue(second.read());
        verify(notificationRepository, org.mockito.Mockito.times(1)).saveAndFlush(any());
    }

    private static User createUser(Long id, String role, boolean active) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole(role);
        user.setActive(active);
        return user;
    }

    private static Notification createNotification(
            Long id,
            User user,
            String type,
            String message,
            boolean read) throws Exception {
        Notification notification = new Notification();
        setId(notification, id);
        notification.setUser(user);
        notification.setNotificationType(type);
        notification.setMessage(message);
        notification.setRead(read);
        notification.setCreatedAt(OffsetDateTime.parse("2026-12-12T18:30:00+05:30"));
        return notification;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
