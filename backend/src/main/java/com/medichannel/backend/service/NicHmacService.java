package com.medichannel.backend.service;

import com.medichannel.backend.config.EmailHmacProperties;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class NicHmacService {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String PROPERTY_NAME = "medichannel.security.email-hmac.key";
    private static final String DOMAIN_PREFIX = "nic:";
    private static final int MINIMUM_KEY_LENGTH_BYTES = 32;

    private final byte[] key;

    public NicHmacService(EmailHmacProperties properties) {
        Objects.requireNonNull(properties, "HMAC properties must not be null");
        String configuredKey = properties.getKey();
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new IllegalStateException(
                    "Required configuration property is missing: " + PROPERTY_NAME);
        }

        byte[] keyBytes = configuredKey.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MINIMUM_KEY_LENGTH_BYTES) {
            throw new IllegalStateException(
                    "Configuration property must contain at least "
                            + MINIMUM_KEY_LENGTH_BYTES + " UTF-8 bytes: " + PROPERTY_NAME);
        }
        this.key = keyBytes.clone();
    }

    public String computeNicHmac(String nic) {
        if (nic == null) {
            throw new IllegalArgumentException("NIC must not be null");
        }

        String normalizedNic = nic.trim().toUpperCase(Locale.ROOT);
        if (normalizedNic.isEmpty()) {
            throw new IllegalArgumentException("NIC must not be blank");
        }

        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            byte[] digest = mac.doFinal(
                    (DOMAIN_PREFIX + normalizedNic).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("Unable to compute NIC HMAC-SHA256", exception);
        }
    }
}
