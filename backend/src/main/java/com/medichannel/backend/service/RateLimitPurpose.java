package com.medichannel.backend.service;

import java.time.Duration;

public enum RateLimitPurpose {
    ACTIVATION_ATTEMPT(10, Duration.ofMinutes(15)),
    ADMIN_STAFF_CREATE(5, Duration.ofHours(1)),
    ADMIN_ACTIVATION_REISSUE(5, Duration.ofHours(1));

    private final long limit;
    private final Duration window;

    RateLimitPurpose(long limit, Duration window) {
        this.limit = limit;
        this.window = window;
    }

    public long limit() {
        return limit;
    }

    public long windowSeconds() {
        return window.toSeconds();
    }
}
