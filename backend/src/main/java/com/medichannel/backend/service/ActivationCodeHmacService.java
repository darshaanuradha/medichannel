package com.medichannel.backend.service;

import com.medichannel.backend.config.StaffActivationHmacProperties;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class ActivationCodeHmacService {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String ACTIVE_VERSION_PROPERTY =
            "medichannel.security.staff-activation-hmac.active-key-version";
    private static final String KEY_RING_PROPERTY =
            "medichannel.security.staff-activation-hmac.key-ring";
    private static final byte[] DOMAIN_SEPARATOR =
            "MediChannel:staff-activation-code:HMAC:v1\u0000"
                    .getBytes(StandardCharsets.US_ASCII);
    private static final int DIGEST_LENGTH_BYTES = 32;

    private final VersionedKeyRing keyRing;

    public ActivationCodeHmacService(StaffActivationHmacProperties properties) {
        Objects.requireNonNull(properties, "Activation HMAC properties must not be null");
        this.keyRing = new VersionedKeyRing(
                properties.getActiveKeyVersion(),
                properties.getKeyRing(),
                ACTIVE_VERSION_PROPERTY,
                KEY_RING_PROPERTY);
    }

    public VersionedDigest computeForActiveKey(String activationCode) {
        short keyVersion = keyRing.activeKeyVersion();
        return new VersionedDigest(
                keyVersion,
                computeForKeyVersion(keyVersion, activationCode));
    }

    public byte[] computeForKeyVersion(short keyVersion, String activationCode) {
        if (activationCode == null || activationCode.isBlank()) {
            throw new IllegalArgumentException("Activation code must not be blank");
        }

        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(keyRing.keyForVersion(keyVersion), ALGORITHM));
            mac.update(DOMAIN_SEPARATOR);
            byte[] digest = mac.doFinal(activationCode.getBytes(StandardCharsets.UTF_8));
            if (digest.length != DIGEST_LENGTH_BYTES) {
                throw new IllegalStateException("Unexpected activation HMAC digest length");
            }
            return digest;
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("Unable to compute activation-code HMAC-SHA-256");
        }
    }

    public boolean verify(
            short keyVersion,
            String activationCode,
            byte[] expectedDigest) {
        if (expectedDigest == null || expectedDigest.length != DIGEST_LENGTH_BYTES) {
            return false;
        }
        return MessageDigest.isEqual(
                computeForKeyVersion(keyVersion, activationCode),
                expectedDigest);
    }
}
