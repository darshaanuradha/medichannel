package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CreateWalkInAppointmentRequest;
import com.medichannel.backend.dto.ManagerPatientSearchResponse;
import com.medichannel.backend.dto.ManagerReceptionAppointmentResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.RecordManagerPaymentRequest;
import com.medichannel.backend.security.ClientIpResolver;
import com.medichannel.backend.service.ManagerReceptionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Manager endpoints for reception desk appointment queue and operations (MN-03).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/appointments")
public class ManagerReceptionController {

    private final ManagerReceptionService receptionService;

    public ManagerReceptionController(ManagerReceptionService receptionService) {
        this.receptionService = Objects.requireNonNull(receptionService);
    }

    @GetMapping
    public ResponseEntity<PageResponse<ManagerReceptionAppointmentResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date,
            @RequestParam(required = false) @Positive Long sessionId,
            @RequestParam(required = false)
                    @Pattern(
                            regexp = "BOOKED|ARRIVED|IN_CONSULTATION|COMPLETED|NO_SHOW|CANCELLED",
                            message = "Invalid appointment status")
                    String status,
            @RequestParam(required = false) @Positive Integer appointmentNumber) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(receptionService.list(page, size, date, sessionId, status, appointmentNumber));
    }

    @PatchMapping("/{id}/arrive")
    public ResponseEntity<ManagerReceptionAppointmentResponse> markArrived(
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
                .body(receptionService.markArrived(id, actorUserId, clientIp));
    }

    @PostMapping("/{id}/payment")
    public ResponseEntity<ManagerReceptionAppointmentResponse> recordPayment(
            @PathVariable @Positive Long id,
            @Valid @RequestBody RecordManagerPaymentRequest request,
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
                .body(receptionService.recordPayment(id, request, actorUserId, clientIp));
    }

    @GetMapping("/patients")
    public ResponseEntity<List<ManagerPatientSearchResponse>> searchPatients(
            @RequestParam("q") String query) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(receptionService.searchPatients(query));
    }

    @PostMapping("/walk-in")
    public ResponseEntity<ManagerReceptionAppointmentResponse> createWalkIn(
            @Valid @RequestBody CreateWalkInAppointmentRequest request,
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
                .body(receptionService.createWalkIn(request, actorUserId, clientIp));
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
