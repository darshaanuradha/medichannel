package com.medichannel.backend.controller;

import com.medichannel.backend.dto.FirstLoginPasswordChangeRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.service.StaffPasswordService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AD-03 (proposed — pending TL-01/TL-02 approval of path and semantics): a staff member replaces
 * an ADMIN-issued temporary password. Unauthenticated like login, because login refuses to issue a
 * session while a password change is required. Errors are generic and never echo input.
 */
@RestController
@RequestMapping("/api/v1/auth/first-login-password")
public class FirstLoginPasswordController {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";
    private static final String INVALID_PASSWORD_MESSAGE =
            "New password must have at least 8 characters with a letter, a digit and a symbol, "
                    + "and must differ from the temporary password";

    private final StaffPasswordService staffPasswordService;

    public FirstLoginPasswordController(StaffPasswordService staffPasswordService) {
        this.staffPasswordService = staffPasswordService;
    }

    @PostMapping
    public ResponseEntity<Void> changePassword(@Valid @RequestBody FirstLoginPasswordChangeRequest request) {
        staffPasswordService.completeFirstLoginChange(
                request.email(), request.temporaryPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<Map<String, String>> handleInvalidCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", INVALID_CREDENTIALS_MESSAGE));
    }

    @ExceptionHandler({
        PasswordComplexityException.class,
        StaffPasswordService.NewPasswordReusedException.class
    })
    ResponseEntity<Map<String, String>> handleInvalidNewPassword() {
        return ResponseEntity.badRequest().body(Map.of("error", INVALID_PASSWORD_MESSAGE));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class})
    ResponseEntity<Map<String, String>> handleMalformedRequest() {
        return ResponseEntity.badRequest().body(Map.of("error", "Invalid request"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpected() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Password change failed"));
    }
}
