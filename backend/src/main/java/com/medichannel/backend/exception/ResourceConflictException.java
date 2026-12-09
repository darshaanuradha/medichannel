package com.medichannel.backend.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Thrown when a request conflicts with existing state or uniqueness constraints.
 */
public class ResourceConflictException extends RuntimeException {

    private final Map<String, String> fieldErrors;

    public ResourceConflictException(String message) {
        this(message, Map.of());
    }

    public ResourceConflictException(String message, Map<String, String> fieldErrors) {
        super(message);
        this.fieldErrors = fieldErrors == null || fieldErrors.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}
