package com.medichannel.backend.controller;

import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.RevokedTokenService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthenticationController {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";

    private final AuthenticationService authenticationService;
    private final RevokedTokenService revokedTokenService;

    public AuthenticationController(
            AuthenticationService authenticationService,
            RevokedTokenService revokedTokenService) {
        this.authenticationService = authenticationService;
        this.revokedTokenService = revokedTokenService;
    }

    @PostMapping("/login")
    public AuthenticationResult login(@Valid @RequestBody LoginRequest request) {
        return authenticationService.authenticate(request);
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

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<Map<String, String>> handleInvalidCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", INVALID_CREDENTIALS_MESSAGE));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> handleMalformedRequest() {
        return ResponseEntity.badRequest()
                .body(Map.of("error", "Invalid request"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleAuthenticationFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Authentication failed"));
    }
}
