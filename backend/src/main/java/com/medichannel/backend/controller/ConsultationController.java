package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ConsultationChatMessageRequest;
import com.medichannel.backend.dto.ConsultationChatMessageResponse;
import com.medichannel.backend.dto.CustomerConsultationRoomResponse;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.ConsultationRoomService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/appointments/me/{appointmentId}/consultation")
public class ConsultationController {

    private final ConsultationRoomService consultationRoomService;
    private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

    public ConsultationController(
            ConsultationRoomService consultationRoomService,
            ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider) {
        this.consultationRoomService = Objects.requireNonNull(consultationRoomService);
        this.messagingTemplateProvider = Objects.requireNonNull(messagingTemplateProvider);
    }

    @GetMapping
    public ResponseEntity<CustomerConsultationRoomResponse> getConsultationRoom(
            Authentication authentication,
            @PathVariable Long appointmentId) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerConsultationRoomResponse room =
                consultationRoomService.getCustomerConsultationRoom(userId, appointmentId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(room);
    }

    @PostMapping("/messages")
    public ResponseEntity<ConsultationChatMessageResponse> sendMessage(
            Authentication authentication,
            @PathVariable Long appointmentId,
            @Valid @RequestBody ConsultationChatMessageRequest request) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        ConsultationChatMessageResponse saved = consultationRoomService.sendConsultationMessage(
                userId, "CUSTOMER", appointmentId, request.content());

        SimpMessagingTemplate messagingTemplate = messagingTemplateProvider.getIfAvailable();
        if (messagingTemplate != null) {
            messagingTemplate.convertAndSend("/topic/consultations/" + appointmentId, saved);
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(saved);
    }

    private static Long extractAuthenticatedCustomerId(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long userId)
                || !(authentication.getDetails() instanceof JwtAuthenticationDetails)
                || authentication.getAuthorities().size() != 1) {
            return null;
        }

        String authority = authentication.getAuthorities().iterator().next().getAuthority();
        if (!"ROLE_CUSTOMER".equals(authority)) {
            throw new AccessDeniedException("Access denied");
        }
        return userId;
    }

    @ExceptionHandler(ConsultationRoomService.AppointmentNotFoundException.class)
    ResponseEntity<Map<String, String>> handleNotFound(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler({
        ConsultationRoomService.OnlineConsultationNotApplicableException.class,
        ConsultationRoomService.ConsultationNotStartedException.class,
        ConsultationRoomService.ConsultationEndedException.class
    })
    ResponseEntity<Map<String, String>> handleRoomStateConflict(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(ConsultationRoomService.InvalidChatMessageException.class)
    ResponseEntity<Map<String, Object>> handleInvalidMessage(
            ConsultationRoomService.InvalidChatMessageException exception) {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of(
                        "error", exception.getMessage(),
                        "fieldErrors", Map.of("content", exception.getMessage())));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, String>> handleAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Access denied"));
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<Map<String, String>> handleMalformedRequest() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Invalid consultation request"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Unable to process consultation request"));
    }
}
