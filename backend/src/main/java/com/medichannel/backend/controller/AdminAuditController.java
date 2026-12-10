package com.medichannel.backend.controller;

import com.medichannel.backend.dto.AdminAuditEventPageResponse;
import com.medichannel.backend.dto.AdminSystemOverviewResponse;
import com.medichannel.backend.service.AdminAuditQueryService;
import java.time.OffsetDateTime;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * AD-04 (proposed — pending TL-01/TL-02 approval): read-only ADMIN audit view and system overview.
 * There are deliberately no create, update or delete endpoints. ADMIN-only access is enforced in
 * SecurityConfig. Responses are {@code no-store} and error bodies are generic.
 */
@RestController
public class AdminAuditController {

    private static final String INVALID_REQUEST_MESSAGE = "Invalid audit request";
    private static final String UNEXPECTED_MESSAGE = "Audit request failed";

    private final AdminAuditQueryService adminAuditQueryService;

    public AdminAuditController(AdminAuditQueryService adminAuditQueryService) {
        this.adminAuditQueryService = adminAuditQueryService;
    }

    @GetMapping("/api/v1/admin/audit-events")
    public ResponseEntity<AdminAuditEventPageResponse> listEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) Long targetId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    OffsetDateTime to) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(adminAuditQueryService.listEvents(
                        page, size, action, actorId, targetType, targetId, from, to));
    }

    @GetMapping("/api/v1/admin/system-overview")
    public ResponseEntity<AdminSystemOverviewResponse> overview() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(adminAuditQueryService.overview());
    }

    @ExceptionHandler({
        AdminAuditQueryService.InvalidAuditQueryException.class,
        MethodArgumentTypeMismatchException.class,
        IllegalArgumentException.class
    })
    ResponseEntity<Map<String, String>> handleInvalidRequest() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", INVALID_REQUEST_MESSAGE));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpected() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", UNEXPECTED_MESSAGE));
    }
}
