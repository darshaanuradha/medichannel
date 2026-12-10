package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CreateManagerDoctorRequest;
import com.medichannel.backend.dto.EligibleDoctorUserResponse;
import com.medichannel.backend.dto.ManagerDoctorResponse;
import com.medichannel.backend.dto.ManagerStatusUpdateRequest;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.UpdateManagerDoctorRequest;
import com.medichannel.backend.service.ManagerDoctorService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * Manager endpoints for maintaining doctor profiles and listing eligible DOCTOR users (MN-01).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/doctors")
public class ManagerDoctorController {

    private final ManagerDoctorService doctorService;

    public ManagerDoctorController(ManagerDoctorService doctorService) {
        this.doctorService = Objects.requireNonNull(doctorService);
    }

    @GetMapping("/eligible-users")
    public ResponseEntity<List<EligibleDoctorUserResponse>> listEligibleUsers() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(doctorService.listEligibleUsers());
    }

    @GetMapping
    public ResponseEntity<PageResponse<ManagerDoctorResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) @Positive Long specialisationId,
            @RequestParam(required = false) @Size(max = 150) String search) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(doctorService.list(page, size, active, specialisationId, search));
    }

    @PostMapping
    public ResponseEntity<ManagerDoctorResponse> create(
            @Valid @RequestBody CreateManagerDoctorRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(doctorService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ManagerDoctorResponse> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody UpdateManagerDoctorRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(doctorService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ManagerDoctorResponse> updateStatus(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManagerStatusUpdateRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(doctorService.updateStatus(id, request.active()));
    }
}
