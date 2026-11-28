package com.medichannel.backend.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GlobalExceptionHandlerTest {

    @Test
    void returnsGenericBadRequestForPasswordPolicyFailures() {
        String submittedPassword = "synthetic-invalid-password";
        PasswordComplexityException exception = new PasswordComplexityException();

        var response = new GlobalExceptionHandler()
                .handlePasswordComplexityException(exception);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(
                "Password does not meet complexity requirements",
                response.getBody().get("error"));
        assertFalse(response.getBody().toString().contains(submittedPassword));
    }
}
