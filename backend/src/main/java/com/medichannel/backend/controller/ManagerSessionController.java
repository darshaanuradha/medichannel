package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ManagerSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.service.ManagerSessionService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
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
}
