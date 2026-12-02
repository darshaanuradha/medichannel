package com.medichannel.backend.service;

import com.medichannel.backend.config.ClinicalEncryptionProperties;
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

/**
 * AES-256-GCM for clinical text. The envelope is "v2:nonce:ciphertext". The
 * caller passes a context (for example the table, column and appointment), which
 * is bound into the authenticated data. A value moved to another row or column
 * therefore fails to decrypt instead of passing as genuine.
 */
@Service
public class ClinicalEncryptionService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final String PROPERTY_NAME = "medichannel.security.clinical-encryption.key";
    private static final String VERSION = "v2";
    private static final String AAD_PREFIX = "medichannel-clinical-v2|";
    private static final int KEY_LENGTH_BYTES = 32;
    private static final int NONCE_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final int TAG_LENGTH_BYTES = TAG_LENGTH_BITS / 8;

    private final SecretKeySpec key;
    private final SecureRandom secureRandom = new SecureRandom();

    public ClinicalEncryptionService(ClinicalEncryptionProperties properties) {
        Objects.requireNonNull(properties, "Clinical encryption properties must not be null");
        String encodedKey = properties.getKey();
        if (encodedKey == null || encodedKey.isBlank()) {
            throw new IllegalStateException(
                    "Required configuration property is missing: " + PROPERTY_NAME);
        }
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Configuration property must contain a Base64-encoded AES-256 key: " + PROPERTY_NAME,
                    exception);
        }
        if (keyBytes.length != KEY_LENGTH_BYTES) {
            throw new IllegalStateException(
                    "Configuration property must decode to exactly "
                            + KEY_LENGTH_BYTES + " bytes: " + PROPERTY_NAME);
        }
        this.key = new SecretKeySpec(keyBytes, "AES");
    }

    public String encrypt(String plaintext, String context) {
        Objects.requireNonNull(plaintext, "Clinical plaintext must not be null");
        byte[] aad = authenticatedData(context);
        byte[] nonce = new byte[NONCE_LENGTH_BYTES];
        secureRandom.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(aad);
            byte[] sealed = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return VERSION + ":"
                    + Base64.getEncoder().encodeToString(nonce) + ":"
                    + Base64.getEncoder().encodeToString(sealed);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt clinical value", exception);
        }
    }

    public String decrypt(String envelope, String context) {
        Objects.requireNonNull(envelope, "Clinical ciphertext envelope must not be null");
        byte[] aad = authenticatedData(context);
        String[] parts = envelope.split(":", -1);
        if (parts.length != 3 || !VERSION.equals(parts[0])) {
            throw new IllegalArgumentException("Malformed clinical ciphertext envelope");
        }
        byte[] nonce;
        byte[] sealed;
        try {
            nonce = Base64.getDecoder().decode(parts[1]);
            sealed = Base64.getDecoder().decode(parts[2]);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Malformed clinical ciphertext envelope", exception);
        }
        if (nonce.length != NONCE_LENGTH_BYTES || sealed.length < TAG_LENGTH_BYTES) {
            throw new IllegalArgumentException("Malformed clinical ciphertext envelope");
        }
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(aad);
            byte[] plaintext = cipher.doFinal(sealed);
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(plaintext))
                    .toString();
        } catch (AEADBadTagException exception) {
            throw new IllegalArgumentException("Invalid clinical ciphertext envelope", exception);
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("Decrypted clinical value is not valid UTF-8", exception);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to decrypt clinical value", exception);
        }
    }

    private static byte[] authenticatedData(String context) {
        Objects.requireNonNull(context, "Clinical context must not be null");
        if (context.isBlank()) {
            throw new IllegalArgumentException("Clinical context must not be blank");
        }
        return (AAD_PREFIX + context).getBytes(StandardCharsets.UTF_8);
    }
}
