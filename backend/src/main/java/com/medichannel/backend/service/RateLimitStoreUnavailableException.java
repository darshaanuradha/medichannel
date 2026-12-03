package com.medichannel.backend.service;

public final class RateLimitStoreUnavailableException extends RuntimeException {

    public RateLimitStoreUnavailableException() {
        super("Rate-limit enforcement is unavailable");
    }
}
