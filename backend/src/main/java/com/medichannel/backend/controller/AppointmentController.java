package com.medichannel.backend.controller;

import com.medichannel.backend.dto.AppointmentResponse;
import com.medichannel.backend.dto.BookAppointmentRequest;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.service.AppointmentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AppointmentResponse book(
            @AuthenticationPrincipal Long authenticatedUserId,
            @Valid @RequestBody BookAppointmentRequest request) {
        return appointmentService.book(authenticatedUserId, request);
    }

    @PostMapping("/{appointmentId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long appointmentId) {
        appointmentService.cancel(authenticatedUserId, appointmentId);
    }

    @GetMapping("/me")
    public PageResponse<AppointmentResponse> findMyAppointments(
            @AuthenticationPrincipal Long authenticatedUserId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return appointmentService.findMyAppointments(authenticatedUserId, page, size);
    }
}
