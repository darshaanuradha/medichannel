package com.medichannel.backend.service;

import com.medichannel.backend.config.StaffDisplayNameEncryptionProperties;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class StaffDisplayNameEncryptionService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final String KEY_ALGORITHM = "AES";
    private static final String ACTIVE_VERSION_PROPERTY =
            "medichannel.security.staff-display-name-encryption.active-key-version";
    private static final String KEY_RING_PROPERTY =
            "medichannel.security.staff-display-name-encryption.key-ring";
    private static final String AAD_PREFIX = "MediChannel:staff-display-name:users:";
    private static final String AAD_FIELD = ":display_name:key-version:";
    private static final int NONCE_LENGTH_BYTES = 12;
    private static final int AUTHENTICATION_TAG_LENGTH_BITS = 128;
    private static final int AUTHENTICATION_TAG_LENGTH_BYTES =
            AUTHENTICATION_TAG_LENGTH_BITS / 8;

    private final VersionedKeyRing keyRing;
    private final SecureRandom secureRandom;

    public StaffDisplayNameEncryptionService(
            StaffDisplayNameEncryptionProperties properties) {
        Objects.requireNonNull(properties, "Display-name encryption properties must not be null");
        this.keyRing = new VersionedKeyRing(
                properties.getActiveKeyVersion(),
                properties.getKeyRing(),
                ACTIVE_VERSION_PROPERTY,
                KEY_RING_PROPERTY);
        this.secureRandom = new SecureRandom();
    }

    public String encrypt(long userId, String displayName) {
        validateUserId(userId);
        Objects.requireNonNull(displayName, "Display name must not be null");

        short keyVersion = keyRing.activeKeyVersion();
        byte[] nonce = new byte[NONCE_LENGTH_BYTES];
        secureRandom.nextBytes(nonce);

        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(
                    Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(keyRing.keyForVersion(keyVersion), KEY_ALGORITHM),
                    new GCMParameterSpec(AUTHENTICATION_TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(additionalAuthenticatedData(userId, keyVersion));
            byte[] ciphertextAndTag =
                    cipher.doFinal(displayName.getBytes(StandardCharsets.UTF_8));
            return "v" + keyVersion + ":"
                    + Base64.getEncoder().encodeToString(nonce) + ":"
                    + Base64.getEncoder().encodeToString(ciphertextAndTag);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt staff display name");
        }
    }

    public String decrypt(long userId, String envelope) {
        validateUserId(userId);
        if (envelope == null) {
            throw malformedEnvelope();
        }

        String[] parts = envelope.split(":", -1);
        if (parts.length != 3) {
            throw malformedEnvelope();
        }
        short keyVersion = parseEnvelopeVersion(parts[0]);
        byte[] nonce = decodeCanonicalBase64(parts[1]);
        byte[] ciphertextAndTag = decodeCanonicalBase64(parts[2]);
        if (nonce.length != NONCE_LENGTH_BYTES
                || ciphertextAndTag.length < AUTHENTICATION_TAG_LENGTH_BYTES) {
            throw malformedEnvelope();
        }

        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    new SecretKeySpec(keyRing.keyForVersion(keyVersion), KEY_ALGORITHM),
                    new GCMParameterSpec(AUTHENTICATION_TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(additionalAuthenticatedData(userId, keyVersion));
            byte[] plaintext = cipher.doFinal(ciphertextAndTag);
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(plaintext))
                    .toString();
        } catch (AEADBadTagException exception) {
            throw new IllegalArgumentException("Invalid staff display-name ciphertext");
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("Invalid staff display-name ciphertext");
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to decrypt staff display name");
        }
    }

    private static byte[] additionalAuthenticatedData(long userId, short keyVersion) {
        return (AAD_PREFIX + userId + AAD_FIELD + keyVersion)
                .getBytes(StandardCharsets.UTF_8);
    }

    private static short parseEnvelopeVersion(String version) {
        if (version == null || !version.matches("v[1-9][0-9]*")) {
            throw malformedEnvelope();
        }

        try {
            int parsedVersion = Integer.parseInt(version.substring(1));
            if (parsedVersion > Short.MAX_VALUE) {
                throw malformedEnvelope();
            }
            return (short) parsedVersion;
        } catch (NumberFormatException exception) {
            throw malformedEnvelope();
        }
    }

    private static byte[] decodeCanonicalBase64(String value) {
        try {
            byte[] decoded = Base64.getDecoder().decode(value);
            if (!Base64.getEncoder().encodeToString(decoded).equals(value)) {
                throw malformedEnvelope();
            }
            return decoded;
        } catch (IllegalArgumentException exception) {
            throw malformedEnvelope();
        }
    }

    private static void validateUserId(long userId) {
        if (userId <= 0) {
            throw new IllegalArgumentException("User ID must be positive");
        }
    }

    private static IllegalArgumentException malformedEnvelope() {
        return new IllegalArgumentException("Malformed staff display-name ciphertext");
    }
}
