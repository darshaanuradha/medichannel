package com.medichannel.backend.exception;

public class DoctorProfileMissingException extends RuntimeException {

    public DoctorProfileMissingException() {
        super("Doctor profile is not available");
    }
}
