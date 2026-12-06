package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CustomerProfileResponse;
import com.medichannel.backend.dto.CustomerProfileUpdateRequest;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.CustomerProfileService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers/me/profile")
public class CustomerProfileController {

    private final CustomerProfileService customerProfileService;

    public CustomerProfileController(CustomerProfileService customerProfileService) {
        this.customerProfileService = Objects.requireNonNull(customerProfileService);
    }

    @GetMapping
    public ResponseEntity<CustomerProfileResponse> getMyProfile(Authentication authentication) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerProfileResponse profile = customerProfileService.getProfile(userId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(profile);
    }

    @PutMapping
    public ResponseEntity<CustomerProfileResponse> updateMyProfile(
            Authentication authentication,
            @Valid @RequestBody CustomerProfileUpdateRequest request) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerProfileResponse updated = customerProfileService.updateProfile(userId, request);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(updated);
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

    @ExceptionHandler(CustomerProfileService.ProfileNotFoundException.class)
    ResponseEntity<Map<String, String>> handleProfileNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Customer profile was not found"));
    }

    @ExceptionHandler(CustomerProfileService.ProfileConflictException.class)
    ResponseEntity<Map<String, String>> handleProfileConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Profile could not be updated"));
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
                .body(Map.of("error", "Invalid profile request"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Unable to process profile request"));
    }
}
