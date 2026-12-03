package com.medichannel.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Key for clinical text (consultation notes, chat). Kept separate from the
 * email key so one key leak does not expose both kinds of data.
 */
@Component
public class ClinicalEncryptionProperties {

    private final String key;

    public ClinicalEncryptionProperties(
            @Value("${medichannel.security.clinical-encryption.key:${MEDICHANNEL_SECURITY_CLINICAL_ENCRYPTION_KEY:}}")
            String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
