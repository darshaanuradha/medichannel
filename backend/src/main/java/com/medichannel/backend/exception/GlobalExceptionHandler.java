package com.medichannel.backend.exception;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(PasswordComplexityException.class)
    public ResponseEntity<Map<String, String>> handlePasswordComplexityException(
            PasswordComplexityException exception) {

        return ResponseEntity.badRequest()
                .body(Map.of("error", "Password does not meet complexity requirements"));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, String>> handleRuntimeException(
            RuntimeException exception) {

        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationException(
            MethodArgumentNotValidException exception) {

        List<FieldError> sortedErrors = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .sorted(Comparator
                        .comparing(FieldError::getField)
                        .thenComparingInt(GlobalExceptionHandler::constraintPriority))
                .toList();

        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fieldError : sortedErrors) {
            String message = fieldError.getDefaultMessage();
            if (message != null && !message.isBlank()) {
                fieldErrors.putIfAbsent(fieldError.getField(), message);
            }
        }

        String primaryMessage = fieldErrors.values()
                .stream()
                .findFirst()
                .orElse("Invalid request");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", primaryMessage);
        if (!fieldErrors.isEmpty()) {
            body.put("fieldErrors", fieldErrors);
        }

        return ResponseEntity.badRequest().body(body);
    }

    private static int constraintPriority(FieldError fieldError) {
        String code = fieldError.getCode();
        if ("NotBlank".equals(code) || "NotNull".equals(code) || "NotEmpty".equals(code)) {
            return 0;
        }
        return 1;
    }
}
