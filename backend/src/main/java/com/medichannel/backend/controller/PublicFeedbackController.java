package com.medichannel.backend.controller;

import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.PublicFeedbackResponse;
import com.medichannel.backend.service.PublicFeedbackService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public read-only endpoint exposing only manager-approved doctor feedback (FR-018).
 */
@Validated
@RestController
@RequestMapping("/api/v1/public/feedback")
public class PublicFeedbackController {

    private final PublicFeedbackService publicFeedbackService;

    public PublicFeedbackController(PublicFeedbackService publicFeedbackService) {
        this.publicFeedbackService = Objects.requireNonNull(publicFeedbackService);
    }

    @GetMapping
    public ResponseEntity<PageResponse<PublicFeedbackResponse>> listApproved(
            @RequestParam(required = false) @Positive Long doctorId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(publicFeedbackService.listApproved(doctorId, page, size));
    }
}
