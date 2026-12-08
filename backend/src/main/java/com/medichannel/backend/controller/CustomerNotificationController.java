package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CustomerNotificationPageResponse;
import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.CustomerNotificationService;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/notifications/me")
public class CustomerNotificationController {

    private final CustomerNotificationService customerNotificationService;

    public CustomerNotificationController(
            CustomerNotificationService customerNotificationService) {
        this.customerNotificationService = Objects.requireNonNull(customerNotificationService);
    }

    @GetMapping
    public ResponseEntity<CustomerNotificationPageResponse> listMyNotifications(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerNotificationPageResponse response =
                customerNotificationService.listMyNotifications(userId, page, size, unreadOnly);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @PostMapping("/{notificationId}/read")
    public ResponseEntity<CustomerNotificationResponse> markAsRead(
            Authentication authentication,
            @PathVariable Long notificationId) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerNotificationResponse updated =
                customerNotificationService.markAsRead(userId, notificationId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(updated);
    }

    private static Long extractAuthenticatedCustomerId(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long userId)
                || !(authentication.getDetails() instanceof JwtAuthenticationDetails)
                || authentication.getAuthorities().size() != 1) {
            return null;
        }

        String authority = authentication.getAuthorities().iterator().next().getAuthority();
        if (!"ROLE_CUSTOMER".equals(authority)) {
            throw new AccessDeniedException("Access denied");
        }
        return userId;
    }

    @ExceptionHandler(CustomerNotificationService.NotificationNotFoundException.class)
    ResponseEntity<Map<String, String>> handleNotFound(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler({
        CustomerNotificationService.InvalidNotificationQueryException.class,
        MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<Map<String, String>> handleInvalidRequest(Exception exception) {
        String message = exception instanceof CustomerNotificationService.InvalidNotificationQueryException
                ? exception.getMessage()
                : "Invalid notification query parameter";
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", message));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, String>> handleAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Access denied"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Unable to process notification request"));
    }
}
