package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CustomerDashboardResponse;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.CustomerDashboardService;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers/me/dashboard")
public class CustomerDashboardController {

    private static final Logger LOGGER = LoggerFactory.getLogger(CustomerDashboardController.class);

    private final CustomerDashboardService customerDashboardService;

    public CustomerDashboardController(CustomerDashboardService customerDashboardService) {
        this.customerDashboardService = Objects.requireNonNull(customerDashboardService);
    }

    @GetMapping
    public ResponseEntity<CustomerDashboardResponse> getMyDashboard(Authentication authentication) {
        Long userId = extractAuthenticatedCustomerId(authentication);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        CustomerDashboardResponse dashboard = customerDashboardService.getMyDashboard(userId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(dashboard);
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

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, String>> handleAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Access denied"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure(RuntimeException exception) {
        LOGGER.error("Unexpected failure loading customer dashboard", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Unable to load customer dashboard"));
    }
}
