package com.medichannel.backend.exception;

public class PatientProfileMissingException extends RuntimeException {

    public PatientProfileMissingException() {
        super("Customer profile is not available");
    }
}
