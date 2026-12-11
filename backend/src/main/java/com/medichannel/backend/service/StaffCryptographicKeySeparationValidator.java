package com.medichannel.backend.service;

import com.medichannel.backend.config.ClinicalEncryptionProperties;
import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.config.EmailHmacProperties;
import com.medichannel.backend.config.RateLimitScopeHmacProperties;
import com.medichannel.backend.config.StaffActivationHmacProperties;
import com.medichannel.backend.config.StaffDisplayNameEncryptionProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class StaffCryptographicKeySeparationValidator {

    public StaffCryptographicKeySeparationValidator(
            StaffActivationHmacProperties activationProperties,
            StaffDisplayNameEncryptionProperties displayNameProperties,
            RateLimitScopeHmacProperties rateLimitProperties,
            EmailEncryptionProperties emailEncryptionProperties,
            EmailHmacProperties emailHmacProperties) {
        this(
                activationProperties,
                displayNameProperties,
                rateLimitProperties,
                emailEncryptionProperties,
                emailHmacProperties,
                null);
    }

    @Autowired
    public StaffCryptographicKeySeparationValidator(
            StaffActivationHmacProperties activationProperties,
            StaffDisplayNameEncryptionProperties displayNameProperties,
            RateLimitScopeHmacProperties rateLimitProperties,
            EmailEncryptionProperties emailEncryptionProperties,
            EmailHmacProperties emailHmacProperties,
            ObjectProvider<ClinicalEncryptionProperties> clinicalEncryptionPropertiesProvider) {
        List<byte[]> keyMaterials = new ArrayList<>();
        try {
            keyMaterials.addAll(new VersionedKeyRing(
                    activationProperties.getActiveKeyVersion(),
                    activationProperties.getKeyRing(),
                    "medichannel.security.staff-activation-hmac.active-key-version",
                    "medichannel.security.staff-activation-hmac.key-ring").configuredKeys());
            keyMaterials.addAll(new VersionedKeyRing(
                    displayNameProperties.getActiveKeyVersion(),
                    displayNameProperties.getKeyRing(),
                    "medichannel.security.staff-display-name-encryption.active-key-version",
                    "medichannel.security.staff-display-name-encryption.key-ring").configuredKeys());
            keyMaterials.addAll(new VersionedKeyRing(
                    rateLimitProperties.getActiveKeyVersion(),
                    rateLimitProperties.getKeyRing(),
                    "medichannel.security.rate-limit-scope-hmac.active-key-version",
                    "medichannel.security.rate-limit-scope-hmac.key-ring").configuredKeys());
            keyMaterials.add(decodeEmailEncryptionKey(emailEncryptionProperties.getKey()));
            keyMaterials.add(emailHmacKey(emailHmacProperties.getKey()));
            ClinicalEncryptionProperties clinicalProperties = clinicalEncryptionPropertiesProvider != null
                    ? clinicalEncryptionPropertiesProvider.getIfAvailable()
                    : null;
            if (clinicalProperties != null && clinicalProperties.getKey() != null && !clinicalProperties.getKey().isBlank()) {
                keyMaterials.add(decodeClinicalEncryptionKey(clinicalProperties.getKey()));
            }

            validateDistinctKeyMaterial(keyMaterials);
        } finally {
            keyMaterials.forEach(key -> Arrays.fill(key, (byte) 0));
        }
    }

    private static byte[] decodeClinicalEncryptionKey(String encodedKey) {
        try {
            byte[] key = Base64.getDecoder().decode(encodedKey.trim());
            if (key.length != 32) {
                throw new IllegalStateException(
                        "Clinical encryption key must be 32 bytes for key-separation validation");
            }
            return key;
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Clinical encryption key must be valid Base64 for key-separation validation");
        }
    }

    private static byte[] decodeEmailEncryptionKey(String encodedKey) {
        if (encodedKey == null || encodedKey.isBlank()) {
            throw new IllegalStateException(
                    "Email encryption key is required for key-separation validation");
        }
        try {
            byte[] key = Base64.getDecoder().decode(encodedKey);
            if (key.length != 32) {
                throw new IllegalStateException(
                        "Email encryption key must be 32 bytes for key-separation validation");
            }
            return key;
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Email encryption key must be valid Base64 for key-separation validation");
        }
    }

    private static byte[] emailHmacKey(String configuredKey) {
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new IllegalStateException(
                    "Email HMAC key is required for key-separation validation");
        }
        return configuredKey.getBytes(StandardCharsets.UTF_8);
    }

    private static void validateDistinctKeyMaterial(List<byte[]> keyMaterials) {
        for (int first = 0; first < keyMaterials.size(); first++) {
            for (int second = first + 1; second < keyMaterials.size(); second++) {
                if (MessageDigest.isEqual(
                        keyMaterials.get(first), keyMaterials.get(second))) {
                    throw new IllegalStateException(
                            "Cryptographic key material must be distinct across security purposes and versions");
                }
            }
        }
    }
}
