package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ManagerSpecialisationRequest;
import com.medichannel.backend.dto.ManagerSpecialisationResponse;
import com.medichannel.backend.dto.ManagerStatusUpdateRequest;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.service.ManagerSpecialisationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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
 * Manager endpoints for maintaining clinic specialisations (MN-01).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/specialisations")
public class ManagerSpecialisationController {

    private final ManagerSpecialisationService specialisationService;

    public ManagerSpecialisationController(ManagerSpecialisationService specialisationService) {
        this.specialisationService = Objects.requireNonNull(specialisationService);
    }

    @GetMapping
    public ResponseEntity<PageResponse<ManagerSpecialisationResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) @Size(max = 150) String search) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(specialisationService.list(page, size, active, search));
    }

    @PostMapping
    public ResponseEntity<ManagerSpecialisationResponse> create(
            @Valid @RequestBody ManagerSpecialisationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(specialisationService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ManagerSpecialisationResponse> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManagerSpecialisationRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(specialisationService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ManagerSpecialisationResponse> updateStatus(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManagerStatusUpdateRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(specialisationService.updateStatus(id, request.active()));
    }
}
