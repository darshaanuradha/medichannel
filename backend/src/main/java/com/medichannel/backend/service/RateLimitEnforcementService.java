package com.medichannel.backend.service;

import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class RateLimitEnforcementService {

    private final RateLimitCounterService counterService;

    public RateLimitEnforcementService(RateLimitCounterService counterService) {
        this.counterService = Objects.requireNonNull(counterService);
    }

    public void check(RateLimitPurpose purpose, String scope) {
        RateLimitCounterService.CounterResult result =
                counterService.increment(purpose, scope);
        if (result.requestCount() > purpose.limit()) {
            throw new RateLimitExceededException(result.retryAfterSeconds());
        }
    }
}
