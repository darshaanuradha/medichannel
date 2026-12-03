package com.medichannel.backend.controller;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.service.DoctorScheduleService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/doctor")
public class DoctorScheduleController {

    private final DoctorScheduleService service;

    public DoctorScheduleController(DoctorScheduleService service) {
        this.service = service;
    }

    @GetMapping("/sessions")
    public ResponseEntity<PageResponse<DoctorSessionResponse>> sessions(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(service.listSessions(userId(authentication), page, size));
    }

    @GetMapping("/sessions/{sessionId}/appointments")
    public ResponseEntity<PageResponse<DoctorAppointmentResponse>> appointments(
            Authentication authentication,
            @PathVariable long sessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(service.listAppointments(
                userId(authentication), sessionId, page, size));
    }

    private static long userId(Authentication authentication) {
        return (Long) authentication.getPrincipal();
    }
}
