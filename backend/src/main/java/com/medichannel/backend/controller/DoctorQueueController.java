package com.medichannel.backend.controller;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.service.DoctorQueueService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Queue actions on the signed-in doctor's own sessions. Role DOCTOR only (SecurityConfig). */
@RestController
@RequestMapping("/api/v1/doctor/sessions/{sessionId}")
public class DoctorQueueController {

    private final DoctorQueueService queue;

    public DoctorQueueController(DoctorQueueService queue) {
        this.queue = queue;
    }

    @PostMapping("/start")
    public ResponseEntity<DoctorSessionResponse> start(
            Authentication authentication, @PathVariable long sessionId) {
        return ResponseEntity.ok(queue.startSession(userId(authentication), sessionId));
    }

    @PostMapping("/call-next")
    public ResponseEntity<DoctorAppointmentResponse> callNext(
            Authentication authentication, @PathVariable long sessionId) {
        return ResponseEntity.ok(queue.callNext(userId(authentication), sessionId));
    }

    @PostMapping("/end")
    public ResponseEntity<DoctorSessionResponse> end(
            Authentication authentication, @PathVariable long sessionId) {
        return ResponseEntity.ok(queue.endSession(userId(authentication), sessionId));
    }

    @PostMapping("/appointments/{appointmentId}/arrive")
    public ResponseEntity<DoctorAppointmentResponse> arrive(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId) {
        return ResponseEntity.ok(queue.markArrived(userId(authentication), sessionId, appointmentId));
    }

    @PostMapping("/appointments/{appointmentId}/complete")
    public ResponseEntity<DoctorAppointmentResponse> complete(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId) {
        return ResponseEntity.ok(queue.completeCurrent(userId(authentication), sessionId, appointmentId));
    }

    @PostMapping("/appointments/{appointmentId}/no-show")
    public ResponseEntity<DoctorAppointmentResponse> noShow(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId) {
        return ResponseEntity.ok(queue.markNoShow(userId(authentication), sessionId, appointmentId));
    }

    private static long userId(Authentication authentication) {
        return (Long) authentication.getPrincipal();
    }
}
