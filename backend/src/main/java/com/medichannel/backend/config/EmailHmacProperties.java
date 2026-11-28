package com.medichannel.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class EmailHmacProperties {

    private final String key;

    public EmailHmacProperties(
            @Value("${medichannel.security.email-hmac.key:${MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY:${MEDICCHANNEL_SECURITY_EMAIL_HMAC_KEY:}}}")
            String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
