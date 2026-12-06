package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CreateFeedbackRequest;
import com.medichannel.backend.dto.CustomerChatHistoryResponse;
import com.medichannel.backend.dto.CustomerChatMessageResponse;
import com.medichannel.backend.dto.CustomerConsultationSummaryResponse;
import com.medichannel.backend.dto.CustomerFeedbackResponse;
import com.medichannel.backend.dto.SendChatMessageRequest;
import com.medichannel.backend.service.CustomerConsultationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/appointments/{appointmentId}")
public class CustomerConsultationController {

    private final CustomerConsultationService customerConsultationService;

    public CustomerConsultationController(CustomerConsultationService customerConsultationService) {
        this.customerConsultationService = Objects.requireNonNull(customerConsultationService);
    }

    @GetMapping("/consultation")
    public ResponseEntity<CustomerConsultationSummaryResponse> getConsultationSummary(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long appointmentId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(customerConsultationService.getConsultationSummary(
                        authenticatedUserId, appointmentId));
    }

    @GetMapping("/messages")
    public ResponseEntity<CustomerChatHistoryResponse> getMessages(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long appointmentId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(customerConsultationService.getChatMessages(
                        authenticatedUserId, appointmentId));
    }

    @PostMapping("/messages")
    public ResponseEntity<CustomerChatMessageResponse> sendMessage(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long appointmentId,
            @Valid @RequestBody SendChatMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(customerConsultationService.sendChatMessage(
                        authenticatedUserId, appointmentId, request));
    }

    @GetMapping("/feedback")
    public ResponseEntity<CustomerFeedbackResponse> getFeedback(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long appointmentId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(customerConsultationService.getFeedback(
                        authenticatedUserId, appointmentId));
    }

    @PostMapping("/feedback")
    public ResponseEntity<CustomerFeedbackResponse> submitFeedback(
            @AuthenticationPrincipal Long authenticatedUserId,
            @PathVariable @Positive Long appointmentId,
            @Valid @RequestBody CreateFeedbackRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(customerConsultationService.submitFeedback(
                        authenticatedUserId, appointmentId, request));
    }

    @ExceptionHandler(CustomerConsultationService.FeedbackNotFoundException.class)
    ResponseEntity<Map<String, String>> handleFeedbackNotFound(
            CustomerConsultationService.FeedbackNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }
}
