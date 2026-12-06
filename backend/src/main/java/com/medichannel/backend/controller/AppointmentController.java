package com.medichannel.backend.controller;

import com.medichannel.backend.dto.AppointmentBookingRequest;
import com.medichannel.backend.dto.AppointmentBookingResponse;
import com.medichannel.backend.dto.AppointmentCancellationResponse;
import com.medichannel.backend.dto.CustomerAppointmentDetailResponse;
import com.medichannel.backend.dto.CustomerAppointmentPageResponse;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.AppointmentBookingService;
import com.medichannel.backend.service.AppointmentCancellationService;
import com.medichannel.backend.service.CustomerAppointmentQueryService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/appointments")
public class AppointmentController {

    private final AppointmentBookingService appointmentBookingService;
    private final CustomerAppointmentQueryService customerAppointmentQueryService;
    private final AppointmentCancellationService appointmentCancellationService;

    public AppointmentController(
            AppointmentBookingService appointmentBookingService,
            CustomerAppointmentQueryService customerAppointmentQueryService,
            AppointmentCancellationService appointmentCancellationService) {
        this.appointmentBookingService = Objects.requireNonNull(appointmentBookingService);
        this.customerAppointmentQueryService = Objects.requireNonNull(customerAppointmentQueryService);
        this.appointmentCancellationService = Objects.requireNonNull(appointmentCancellationService);
    }

    @PostMapping
    public ResponseEntity<AppointmentBookingResponse> bookAppointment(
            Authentication authentication,
            @Valid @RequestBody AppointmentBookingRequest request) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        AppointmentBookingResponse response =
                appointmentBookingService.bookAppointment(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @GetMapping("/me")
    public ResponseEntity<CustomerAppointmentPageResponse> listMyAppointments(
            Authentication authentication,
            @RequestParam(required = false) String view,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerAppointmentPageResponse response =
                customerAppointmentQueryService.listMyAppointments(userId, view, page, size);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @GetMapping("/me/{appointmentId}")
    public ResponseEntity<CustomerAppointmentDetailResponse> getMyAppointmentDetail(
            Authentication authentication,
            @PathVariable Long appointmentId) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerAppointmentDetailResponse response =
                customerAppointmentQueryService.getMyAppointmentDetail(userId, appointmentId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @PostMapping("/me/{appointmentId}/cancel")
    public ResponseEntity<AppointmentCancellationResponse> cancelMyAppointment(
            Authentication authentication,
            @PathVariable Long appointmentId) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        AppointmentCancellationResponse response =
                appointmentCancellationService.cancelMyAppointment(userId, appointmentId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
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

    @ExceptionHandler({
        AppointmentBookingService.PatientProfileNotFoundException.class,
        AppointmentBookingService.SessionNotFoundException.class,
        CustomerAppointmentQueryService.AppointmentNotFoundException.class,
        AppointmentCancellationService.AppointmentNotFoundException.class
    })
    ResponseEntity<Map<String, String>> handleNotFound(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler({
        AppointmentBookingService.BookingNotAllowedException.class,
        AppointmentBookingService.BookingClosedException.class,
        AppointmentBookingService.SessionFullException.class,
        AppointmentBookingService.DuplicateActiveBookingException.class,
        AppointmentCancellationService.PaidAppointmentCancellationException.class,
        AppointmentCancellationService.CancellationWindowClosedException.class,
        AppointmentCancellationService.CancellationNotAllowedException.class
    })
    ResponseEntity<Map<String, String>> handleBookingConflict(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(CustomerAppointmentQueryService.InvalidAppointmentViewException.class)
    ResponseEntity<Map<String, String>> handleInvalidQuery(
            CustomerAppointmentQueryService.InvalidAppointmentViewException exception) {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> handleTypeMismatch() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Invalid appointment query parameter"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, String>> handleAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Access denied"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> handleMalformedRequest() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Invalid booking request"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Unable to process appointment request"));
    }
}
