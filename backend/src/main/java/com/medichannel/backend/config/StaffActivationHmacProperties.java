package com.medichannel.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StaffActivationHmacProperties {

    private final String activeKeyVersion;
    private final String keyRing;

    public StaffActivationHmacProperties(
            @Value("${medichannel.security.staff-activation-hmac.active-key-version:${MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_ACTIVE_KEY_VERSION:}}")
                    String activeKeyVersion,
            @Value("${medichannel.security.staff-activation-hmac.key-ring:${MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_KEY_RING:}}")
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
