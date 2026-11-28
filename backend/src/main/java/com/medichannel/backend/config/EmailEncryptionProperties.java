package com.medichannel.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class EmailEncryptionProperties {

    private final String key;

    public EmailEncryptionProperties(
            @Value("${medichannel.security.email-encryption.key:${MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY:${MEDICCHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY:}}}")
            String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
