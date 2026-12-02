package com.medichannel.backend.controller;

import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.dto.AdminCreateAccountRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.service.AdminAccountService;
import com.medichannel.backend.service.UserCreationService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AD-01 (proposed — pending TL-01 approval of path, fields and status codes).
 * ADMIN-only access is enforced in SecurityConfig. Error bodies are generic and never
 * echo submitted email or password values.
 */
@RestController
@RequestMapping("/api/v1/admin/accounts")
public class AdminAccountController {

    private static final String INVALID_REQUEST_MESSAGE = "Invalid account request";
    private static final String CONFLICT_MESSAGE = "Account could not be created";

    private final AdminAccountService adminAccountService;

    public AdminAccountController(AdminAccountService adminAccountService) {
        this.adminAccountService = adminAccountService;
    }

    @PostMapping
    public ResponseEntity<AdminAccountResponse> createStaffAccount(
            @Valid @RequestBody AdminCreateAccountRequest request) {
        AdminAccountResponse response = adminAccountService.createStaffAccount(
                request.email(), request.password(), request.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @ExceptionHandler({
        AdminAccountService.InvalidStaffRoleException.class,
        PasswordComplexityException.class,
        IllegalArgumentException.class,
        HttpMessageNotReadableException.class
    })
    ResponseEntity<Map<String, String>> handleInvalidRequest() {
        return ResponseEntity.badRequest().body(Map.of("error", INVALID_REQUEST_MESSAGE));
    }

    @ExceptionHandler({
        UserCreationService.DuplicateEmailException.class,
        UserCreationService.UserCreationException.class
    })
    ResponseEntity<Map<String, String>> handleConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", CONFLICT_MESSAGE));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpected() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", CONFLICT_MESSAGE));
    }
}
