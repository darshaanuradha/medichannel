package com.medichannel.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RateLimitScopeHmacProperties {

    private final String activeKeyVersion;
    private final String keyRing;

    public RateLimitScopeHmacProperties(
            @Value("${medichannel.security.rate-limit-scope-hmac.active-key-version:${MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_ACTIVE_KEY_VERSION:}}")
                    String activeKeyVersion,
            @Value("${medichannel.security.rate-limit-scope-hmac.key-ring:${MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_KEY_RING:}}")
                    String keyRing) {
        this.activeKeyVersion = activeKeyVersion;
        this.keyRing = keyRing;
    }

    public String getActiveKeyVersion() {
        return activeKeyVersion;
    }

    public String getKeyRing() {
        return keyRing;
    }
}
