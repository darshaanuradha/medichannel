package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ManagerNoticePublishRequest;
import com.medichannel.backend.dto.ManagerNoticeRequest;
import com.medichannel.backend.dto.ManagerNoticeResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.security.ClientIpResolver;
import com.medichannel.backend.service.ManagerNoticeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Manager endpoints for publishing and managing public hospital notices (FR-018 / FR-14).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/notices")
public class ManagerNoticeController {

    private final ManagerNoticeService noticeService;

    public ManagerNoticeController(ManagerNoticeService noticeService) {
        this.noticeService = Objects.requireNonNull(noticeService);
    }

    @GetMapping
    public ResponseEntity<PageResponse<ManagerNoticeResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) Boolean published,
            @RequestParam(required = false) @Size(max = 150) String search) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(noticeService.list(page, size, published, search));
    }

    @PostMapping
    public ResponseEntity<ManagerNoticeResponse> create(
            @Valid @RequestBody ManagerNoticeRequest request,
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
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(noticeService.create(request, actorUserId, clientIp));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ManagerNoticeResponse> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManagerNoticeRequest request,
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
                .body(noticeService.update(id, request, actorUserId, clientIp));
    }

    @PatchMapping("/{id}/publish")
    public ResponseEntity<ManagerNoticeResponse> updatePublishStatus(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManagerNoticePublishRequest request,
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
                .body(noticeService.updatePublishStatus(id, request.published(), actorUserId, clientIp));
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
        noticeService.delete(id, actorUserId, clientIp);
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
