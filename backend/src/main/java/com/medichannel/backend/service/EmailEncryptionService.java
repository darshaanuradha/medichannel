package com.medichannel.backend.service;

import com.medichannel.backend.config.EmailEncryptionProperties;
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
public class EmailEncryptionService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final String KEY_ALGORITHM = "AES";
    private static final String PROPERTY_NAME = "medichannel.security.email-encryption.key";
    private static final String VERSION = "v1";
    private static final byte[] AUTHENTICATED_HEADER = "v1:".getBytes(StandardCharsets.UTF_8);
    private static final int KEY_LENGTH_BYTES = 32;
    private static final int NONCE_LENGTH_BYTES = 12;
    private static final int AUTHENTICATION_TAG_LENGTH_BITS = 128;
    private static final int AUTHENTICATION_TAG_LENGTH_BYTES = AUTHENTICATION_TAG_LENGTH_BITS / 8;

    private final SecretKeySpec key;
    private final SecureRandom secureRandom;

    public EmailEncryptionService(EmailEncryptionProperties properties) {
        Objects.requireNonNull(properties, "Email encryption properties must not be null");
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
                    "Configuration property must contain a Base64-encoded AES-256 key: "
                            + PROPERTY_NAME,
                    exception);
        }
        if (keyBytes.length != KEY_LENGTH_BYTES) {
            throw new IllegalStateException(
                    "Configuration property must decode to exactly "
                            + KEY_LENGTH_BYTES + " bytes: " + PROPERTY_NAME);
        }

        this.key = new SecretKeySpec(keyBytes, KEY_ALGORITHM);
        this.secureRandom = new SecureRandom();
    }

    public String encrypt(String plaintext) {
        Objects.requireNonNull(plaintext, "Email plaintext must not be null");

        byte[] nonce = new byte[NONCE_LENGTH_BYTES];
        secureRandom.nextBytes(nonce);

        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(
                    Cipher.ENCRYPT_MODE,
                    key,
                    new GCMParameterSpec(AUTHENTICATION_TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(AUTHENTICATED_HEADER);
            byte[] ciphertextAndTag = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return VERSION + ":"
                    + Base64.getEncoder().encodeToString(nonce) + ":"
                    + Base64.getEncoder().encodeToString(ciphertextAndTag);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt email value", exception);
        }
    }

    public String decrypt(String envelope) {
        Objects.requireNonNull(envelope, "Email ciphertext envelope must not be null");

        String[] parts = envelope.split(":", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("Malformed email ciphertext envelope");
        }
        if (!VERSION.equals(parts[0])) {
            throw new IllegalArgumentException("Unsupported email ciphertext version");
        }

        byte[] nonce;
        byte[] ciphertextAndTag;
        try {
            nonce = Base64.getDecoder().decode(parts[1]);
            ciphertextAndTag = Base64.getDecoder().decode(parts[2]);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Malformed email ciphertext envelope", exception);
        }
        if (nonce.length != NONCE_LENGTH_BYTES
                || ciphertextAndTag.length < AUTHENTICATION_TAG_LENGTH_BYTES) {
            throw new IllegalArgumentException("Malformed email ciphertext envelope");
        }

        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    key,
                    new GCMParameterSpec(AUTHENTICATION_TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(AUTHENTICATED_HEADER);
            byte[] plaintext = cipher.doFinal(ciphertextAndTag);
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(plaintext))
                    .toString();
        } catch (AEADBadTagException exception) {
            throw new IllegalArgumentException("Invalid email ciphertext envelope", exception);
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("Decrypted email is not valid UTF-8", exception);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to decrypt email value", exception);
        }
    }
}
