package com.medichannel.backend.exception;

public class PasswordComplexityException extends RuntimeException {

    public PasswordComplexityException() {
        super("Password must be at least 8 characters and contain a letter, a number, and a symbol");
    }
}
