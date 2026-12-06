package com.medichannel.backend.controller;

import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionDiscoveryResponse;
import com.medichannel.backend.service.SessionDiscoveryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/sessions")
public class SessionController {

    private final SessionDiscoveryService sessionDiscoveryService;

    public SessionController(SessionDiscoveryService sessionDiscoveryService) {
        this.sessionDiscoveryService = sessionDiscoveryService;
    }

    @GetMapping
    public PageResponse<SessionDiscoveryResponse> findBookableSessions(
            @RequestParam(required = false) @Positive Long doctorId,
            @RequestParam(required = false) @Positive Long specialisationId,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date,
            @RequestParam(required = false)
                    @Pattern(regexp = "PHYSICAL|ONLINE")
                    String type,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return sessionDiscoveryService.findBookableSessions(
                doctorId, specialisationId, date, type, page, size);
    }
}
