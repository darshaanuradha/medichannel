package com.medichannel.backend.controller;

import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.CurrentUserResponse;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.dto.RegistrationRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.CurrentUserDisplayNameService;
import com.medichannel.backend.service.CustomerRegistrationService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.StaffPasswordService;
import com.medichannel.backend.service.UserCreationService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthenticationController {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";
    private static final String INVALID_REGISTRATION_MESSAGE = "Invalid registration request";
    private static final String REGISTRATION_CONFLICT_MESSAGE = "Registration could not be completed";
    private static final String PASSWORD_COMPLEXITY_MESSAGE =
            "Password must be at least 8 characters and contain a letter, a number, and a symbol";

    private final AuthenticationService authenticationService;
    private final RevokedTokenService revokedTokenService;
    private final CustomerRegistrationService customerRegistrationService;
    private final JwtService jwtService;
    private final CurrentUserDisplayNameService displayNameService;

    public AuthenticationController(
            AuthenticationService authenticationService,
            RevokedTokenService revokedTokenService,
            CustomerRegistrationService customerRegistrationService) {
        this(authenticationService, revokedTokenService, customerRegistrationService, null, null);
    }

    @Autowired
    public AuthenticationController(
            AuthenticationService authenticationService,
            RevokedTokenService revokedTokenService,
            CustomerRegistrationService customerRegistrationService,
            ObjectProvider<JwtService> jwtServiceProvider,
            ObjectProvider<CurrentUserDisplayNameService> displayNameServiceProvider) {
        this.authenticationService = authenticationService;
        this.revokedTokenService = revokedTokenService;
        this.customerRegistrationService = customerRegistrationService;
        this.jwtService = jwtServiceProvider != null ? jwtServiceProvider.getIfAvailable() : null;
        this.displayNameService = displayNameServiceProvider != null
                ? displayNameServiceProvider.getIfAvailable()
                : null;
    }

    @PostMapping("/login")
    public AuthenticationResult login(@Valid @RequestBody LoginRequest request) {
        return authenticationService.authenticate(request);
    }

    @PostMapping("/register")
    public ResponseEntity<Void> register(@Valid @RequestBody RegistrationRequest request) {
        customerRegistrationService.registerCustomer(request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @GetMapping("/me")
    public ResponseEntity<CurrentUserResponse> currentUser(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long userId)
                || !(authentication.getDetails() instanceof JwtAuthenticationDetails)
                || authentication.getAuthorities().size() != 1) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String authority = authentication.getAuthorities().iterator().next().getAuthority();
        if (authority == null || !authority.startsWith("ROLE_")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String role = authority.substring("ROLE_".length());
        if (!role.equals("ADMIN")
                && !role.equals("CUSTOMER")
                && !role.equals("DOCTOR")
                && !role.equals("MANAGER")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String displayName = displayNameService != null
                ? displayNameService.resolveDisplayName(userId, role)
                : null;
        return ResponseEntity.ok(new CurrentUserResponse(userId.toString(), role, displayName));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getDetails() instanceof JwtAuthenticationDetails details)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        revokedTokenService.revoke(details.jti(), details.expiresAt());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/ws-token")
    public ResponseEntity<Map<String, String>> issueWebSocketToken(Authentication authentication) {
        if (jwtService == null
                || authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long userId)
                || !(authentication.getDetails() instanceof JwtAuthenticationDetails details)
                || authentication.getAuthorities().size() != 1) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        String authority = authentication.getAuthorities().iterator().next().getAuthority();
        if (authority == null || !authority.startsWith("ROLE_")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        String role = authority.substring("ROLE_".length());
        String wsToken = jwtService.generateWebSocketToken(
                userId.toString(),
                role,
                details.jti(),
                details.expiresAt());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("token", wsToken));
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<Map<String, String>> handleInvalidCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", INVALID_CREDENTIALS_MESSAGE));
    }

    // AD-03 (proposed — pending TL-01/TL-02 review): correct temporary password, change required.
    @ExceptionHandler(StaffPasswordService.PasswordChangeRequiredException.class)
    ResponseEntity<Map<String, String>> handlePasswordChangeRequired() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error", "Password change required", "code", "PASSWORD_CHANGE_REQUIRED"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> handleMalformedRequest() {
        return ResponseEntity.badRequest()
                .body(Map.of("error", "Invalid request"));
    }

    @ExceptionHandler({
        UserCreationService.DuplicateEmailException.class,
        CustomerRegistrationService.DuplicateNicException.class
    })
    ResponseEntity<Map<String, String>> handleDuplicateRegistration() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", REGISTRATION_CONFLICT_MESSAGE));
    }

    @ExceptionHandler(PasswordComplexityException.class)
    ResponseEntity<Map<String, Object>> handleRegistrationPasswordValidation() {
        return ResponseEntity.badRequest()
                .body(Map.of(
                        "error", INVALID_REGISTRATION_MESSAGE,
                        "fieldErrors", Map.of("password", PASSWORD_COMPLEXITY_MESSAGE)));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleAuthenticationFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Authentication failed"));
    }
}
