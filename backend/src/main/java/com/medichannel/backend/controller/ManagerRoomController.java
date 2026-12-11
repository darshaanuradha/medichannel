package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ManagerRoomRequest;
import com.medichannel.backend.dto.ManagerRoomResponse;
import com.medichannel.backend.dto.ManagerStatusUpdateRequest;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.service.ManagerRoomService;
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
 * Manager endpoints for maintaining physical consultation rooms (MN-01).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/rooms")
public class ManagerRoomController {

    private final ManagerRoomService roomService;

    public ManagerRoomController(ManagerRoomService roomService) {
        this.roomService = Objects.requireNonNull(roomService);
    }

    @GetMapping
    public ResponseEntity<PageResponse<ManagerRoomResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) @Size(max = 150) String search) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(roomService.list(page, size, active, search));
    }

    @PostMapping
    public ResponseEntity<ManagerRoomResponse> create(
            @Valid @RequestBody ManagerRoomRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(roomService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ManagerRoomResponse> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManagerRoomRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(roomService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ManagerRoomResponse> updateStatus(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManagerStatusUpdateRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(roomService.updateStatus(id, request.active()));
    }
}
