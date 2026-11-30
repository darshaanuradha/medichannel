package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ActivateStaffRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.service.StaffActivationService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class StaffActivationController {

    private final StaffActivationService staffActivationService;

    public StaffActivationController(StaffActivationService staffActivationService) {
        this.staffActivationService = staffActivationService;
    }

    @PostMapping("/activate-staff")
    public ResponseEntity<Void> activate(
            @Valid @RequestBody ActivateStaffRequest request) {
        staffActivationService.activate(request);
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @ExceptionHandler(StaffActivationService.InvalidStaffActivationException.class)
    ResponseEntity<Map<String, String>> handleInvalidActivation() {
        return activationError(
                HttpStatus.BAD_REQUEST,
                "Unable to activate staff account");
    }

    @ExceptionHandler(PasswordComplexityException.class)
    ResponseEntity<Map<String, String>> handleInvalidPassword(
            PasswordComplexityException exception) {
        return activationError(
                HttpStatus.BAD_REQUEST,
                "Password does not meet complexity requirements");
    }

    @ExceptionHandler({
        MethodArgumentNotValidException.class,
        HttpMessageNotReadableException.class
    })
    ResponseEntity<Map<String, String>> handleInvalidRequest(Exception exception) {
        return activationError(
                HttpStatus.BAD_REQUEST,
                "Invalid staff activation request");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure() {
        return activationError(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Unable to activate staff account");
    }

    private static ResponseEntity<Map<String, String>> activationError(
            HttpStatus status,
            String message) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", message));
    }
}
