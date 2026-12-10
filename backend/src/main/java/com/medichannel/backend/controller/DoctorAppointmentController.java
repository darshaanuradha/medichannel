package com.medichannel.backend.controller;

import com.medichannel.backend.dto.DoctorAppointmentQueueItem;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.UpdateAppointmentStatusRequest;
import com.medichannel.backend.service.DoctorAppointmentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/doctor")
public class DoctorAppointmentController {

    private final DoctorAppointmentService doctorAppointmentService;

    public DoctorAppointmentController(DoctorAppointmentService doctorAppointmentService) {
        this.doctorAppointmentService = doctorAppointmentService;
    }

    @GetMapping("/sessions/{sessionId}/appointments")
    public PageResponse<DoctorAppointmentQueueItem> findSessionQueue(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long sessionId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return doctorAppointmentService.findSessionQueue(
                authenticatedUserId, sessionId, page, size);
    }

    @PatchMapping("/appointments/{appointmentId}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateAppointmentStatus(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long appointmentId,
            @Valid @RequestBody UpdateAppointmentStatusRequest request) {
        doctorAppointmentService.updateAppointmentStatus(
                authenticatedUserId, appointmentId, request);
    }
}
