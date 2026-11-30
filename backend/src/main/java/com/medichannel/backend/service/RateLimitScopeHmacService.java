package com.medichannel.backend.service;

import com.medichannel.backend.config.RateLimitScopeHmacProperties;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class RateLimitScopeHmacService {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String ACTIVE_VERSION_PROPERTY =
            "medichannel.security.rate-limit-scope-hmac.active-key-version";
    private static final String KEY_RING_PROPERTY =
            "medichannel.security.rate-limit-scope-hmac.key-ring";
    private static final byte[] DOMAIN_SEPARATOR =
            "MediChannel:rate-limit-scope:HMAC:v1:"
                    .getBytes(StandardCharsets.US_ASCII);

    private final VersionedKeyRing keyRing;

    public RateLimitScopeHmacService(RateLimitScopeHmacProperties properties) {
        Objects.requireNonNull(properties, "Rate-limit HMAC properties must not be null");
        this.keyRing = new VersionedKeyRing(
                properties.getActiveKeyVersion(),
                properties.getKeyRing(),
                ACTIVE_VERSION_PROPERTY,
                KEY_RING_PROPERTY);
    }

    public VersionedDigest computeForActiveKey(RateLimitPurpose purpose, String scope) {
        short keyVersion = keyRing.activeKeyVersion();
        return new VersionedDigest(
                keyVersion,
                computeForKeyVersion(keyVersion, purpose, scope));
    }

    public byte[] computeForKeyVersion(
            short keyVersion,
            RateLimitPurpose purpose,
            String scope) {
        Objects.requireNonNull(purpose, "Rate-limit purpose must not be null");
        if (scope == null || scope.isBlank()) {
            throw new IllegalArgumentException("Rate-limit scope must not be blank");
        }

        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(keyRing.keyForVersion(keyVersion), ALGORITHM));
            mac.update(DOMAIN_SEPARATOR);
            mac.update(purpose.name().getBytes(StandardCharsets.US_ASCII));
            mac.update((byte) 0);
            return mac.doFinal(scope.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("Unable to compute rate-limit scope HMAC-SHA-256");
        }
    }
}
