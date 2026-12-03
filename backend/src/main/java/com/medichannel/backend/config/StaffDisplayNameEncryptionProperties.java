package com.medichannel.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StaffDisplayNameEncryptionProperties {

    private final String activeKeyVersion;
    private final String keyRing;

    public StaffDisplayNameEncryptionProperties(
            @Value("${medichannel.security.staff-display-name-encryption.active-key-version:${MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_ACTIVE_KEY_VERSION:}}")
                    String activeKeyVersion,
            @Value("${medichannel.security.staff-display-name-encryption.key-ring:${MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_KEY_RING:}}")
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
