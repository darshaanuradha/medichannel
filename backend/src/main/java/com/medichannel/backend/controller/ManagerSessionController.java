package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CancelManagerSessionRequest;
import com.medichannel.backend.dto.CreateManagerSessionRequest;
import com.medichannel.backend.dto.DelayManagerSessionRequest;
import com.medichannel.backend.dto.ManagerSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.UpdateManagerSessionRequest;
import com.medichannel.backend.security.ClientIpResolver;
import com.medichannel.backend.service.ManagerSessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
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
 * Manager endpoints for clinic session management (MN-02).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/sessions")
public class ManagerSessionController {

    private final ManagerSessionService sessionService;

    public ManagerSessionController(ManagerSessionService sessionService) {
        this.sessionService = Objects.requireNonNull(sessionService);
    }

    @GetMapping
    public ResponseEntity<PageResponse<ManagerSessionResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date,
            @RequestParam(required = false) @Positive Long doctorId,
            @RequestParam(required = false) @Positive Long roomId,
            @RequestParam(required = false)
                    @Pattern(
                            regexp = "OPEN|SCHEDULED|IN_PROGRESS|COMPLETED|CANCELLED",
                            message = "Invalid session status")
                    String status) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(sessionService.list(page, size, date, doctorId, roomId, status));
    }

    @PostMapping
    public ResponseEntity<ManagerSessionResponse> create(
            @Valid @RequestBody CreateManagerSessionRequest request,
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
                .body(sessionService.create(request, actorUserId, clientIp));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ManagerSessionResponse> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody UpdateManagerSessionRequest request,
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
                .body(sessionService.update(id, request, actorUserId, clientIp));
    }

    @PatchMapping("/{id}/delay")
    public ResponseEntity<ManagerSessionResponse> delay(
            @PathVariable @Positive Long id,
            @Valid @RequestBody DelayManagerSessionRequest request,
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
                .body(sessionService.delaySession(id, request, actorUserId, clientIp));
    }

    @PatchMapping("/{id}/cancel")
    public ResponseEntity<ManagerSessionResponse> cancel(
            @PathVariable @Positive Long id,
            @Valid @RequestBody(required = false) CancelManagerSessionRequest request,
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
                .body(sessionService.cancelSession(id, request, actorUserId, clientIp));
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
