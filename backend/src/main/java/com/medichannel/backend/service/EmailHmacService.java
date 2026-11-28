package com.medichannel.backend.service;

import com.medichannel.backend.config.EmailHmacProperties;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class EmailHmacService {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String PROPERTY_NAME = "medichannel.security.email-hmac.key";
    private static final int MINIMUM_KEY_LENGTH_BYTES = 32;

    private final byte[] key;

    public EmailHmacService(EmailHmacProperties properties) {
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

    public String computeEmailHmac(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email must not be null");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isEmpty()) {
            throw new IllegalArgumentException("Email must not be blank");
        }

        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            byte[] digest = mac.doFinal(normalizedEmail.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("Unable to compute email HMAC-SHA256", exception);
        }
    }
}
