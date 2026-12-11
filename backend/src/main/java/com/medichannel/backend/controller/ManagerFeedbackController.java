package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ManagerFeedbackResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.security.ClientIpResolver;
import com.medichannel.backend.service.ManagerFeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Manager endpoints for moderating customer feedback (FR-018 / FR-14).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/feedback")
public class ManagerFeedbackController {

    private final ManagerFeedbackService feedbackService;

    public ManagerFeedbackController(ManagerFeedbackService feedbackService) {
        this.feedbackService = Objects.requireNonNull(feedbackService);
    }

    @GetMapping
    public ResponseEntity<PageResponse<ManagerFeedbackResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false)
                    @Pattern(
                            regexp = "(?i)pending|approved|hidden|rejected",
                            message = "Invalid feedback status")
                    String status,
            @RequestParam(required = false) @Positive Long doctorId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(feedbackService.list(page, size, status, doctorId));
    }

    @PatchMapping("/{id}/approve")
    public ResponseEntity<ManagerFeedbackResponse> approve(
            @PathVariable @Positive Long id,
            Authentication authentication,
            HttpServletRequest httpServletRequest) {
        Long actorUserId = authenticatedManagerId(authentication);
        if (actorUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        var resolvedIp = ClientIpResolver.resolve(httpServletRequest);
        String clientIp = resolvedIp != null ? resolvedIp.getHostAddress() : null;
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(feedbackService.approve(id, actorUserId, clientIp));
    }

    @PatchMapping("/{id}/hide")
    public ResponseEntity<ManagerFeedbackResponse> hide(
            @PathVariable @Positive Long id,
            Authentication authentication,
            HttpServletRequest httpServletRequest) {
        Long actorUserId = authenticatedManagerId(authentication);
        if (actorUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        var resolvedIp = ClientIpResolver.resolve(httpServletRequest);
        String clientIp = resolvedIp != null ? resolvedIp.getHostAddress() : null;
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(feedbackService.hide(id, actorUserId, clientIp));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable @Positive Long id,
            Authentication authentication,
            HttpServletRequest httpServletRequest) {
        Long actorUserId = authenticatedManagerId(authentication);
        if (actorUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        var resolvedIp = ClientIpResolver.resolve(httpServletRequest);
        String clientIp = resolvedIp != null ? resolvedIp.getHostAddress() : null;
        feedbackService.delete(id, actorUserId, clientIp);
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private static Long authenticatedManagerId(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long userId)
                || !authentication.getAuthorities().stream()
                        .anyMatch(authority -> "ROLE_MANAGER".equals(authority.getAuthority()))) {
            return null;
        }
        return userId > 0 ? userId : null;
    }
}
