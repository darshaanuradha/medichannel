package com.medichannel.backend.controller;

import com.medichannel.backend.dto.UpdateAppointmentStatusRequest;
import com.medichannel.backend.service.DoctorAppointmentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
