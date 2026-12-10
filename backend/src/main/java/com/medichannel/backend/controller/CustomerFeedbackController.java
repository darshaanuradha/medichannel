package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CreateCustomerFeedbackRequest;
import com.medichannel.backend.dto.CreateFeedbackRequest;
import com.medichannel.backend.dto.CustomerFeedbackResponse;
import com.medichannel.backend.service.CustomerConsultationService;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer endpoint alias for submitting completed-appointment feedback (FR-010 / FR-018).
 */
@RestController
@RequestMapping("/api/v1/customer/feedback")
public class CustomerFeedbackController {

    private final CustomerConsultationService customerConsultationService;

    public CustomerFeedbackController(CustomerConsultationService customerConsultationService) {
        this.customerConsultationService = Objects.requireNonNull(customerConsultationService);
    }

    @PostMapping
    public ResponseEntity<CustomerFeedbackResponse> submitFeedback(
            @AuthenticationPrincipal Long authenticatedUserId,
            @Valid @RequestBody CreateCustomerFeedbackRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(customerConsultationService.submitFeedback(
                        authenticatedUserId,
                        request.appointmentId(),
                        new CreateFeedbackRequest(request.rating(), request.comment())));
    }
}
