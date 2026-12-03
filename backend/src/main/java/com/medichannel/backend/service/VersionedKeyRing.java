package com.medichannel.backend.service;

import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class VersionedKeyRing {

    private static final int KEY_LENGTH_BYTES = 32;
    private static final int MAX_KEY_VERSION = Short.MAX_VALUE;

    private final short activeKeyVersion;
    private final Map<Short, byte[]> keysByVersion;

    VersionedKeyRing(
            String configuredActiveKeyVersion,
            String configuredKeyRing,
            String activeVersionProperty,
            String keyRingProperty) {
        this.activeKeyVersion = parseActiveKeyVersion(
                configuredActiveKeyVersion, activeVersionProperty);
        this.keysByVersion = parseKeyRing(configuredKeyRing, keyRingProperty);

        if (!keysByVersion.containsKey(activeKeyVersion)) {
            throw new IllegalStateException(
                    "Active key version must exist in the configured key ring: "
                            + activeVersionProperty);
        }
    }

    short activeKeyVersion() {
        return activeKeyVersion;
    }

    byte[] keyForVersion(short keyVersion) {
        byte[] key = keysByVersion.get(keyVersion);
        if (key == null) {
            throw new IllegalArgumentException("Unsupported cryptographic key version");
        }
        return key.clone();
    }

    List<byte[]> configuredKeys() {
        return keysByVersion.values().stream().map(byte[]::clone).toList();
    }

    private static short parseActiveKeyVersion(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Required configuration property is missing: " + propertyName);
        }
        if (!value.matches("[1-9][0-9]*")) {
            throw new IllegalStateException(
                    "Configuration property must be a positive SMALLINT key version: "
                            + propertyName);
        }

        try {
            int parsedVersion = Integer.parseInt(value);
            if (parsedVersion > MAX_KEY_VERSION) {
                throw new IllegalStateException(
                        "Configuration property exceeds the supported key-version range: "
                                + propertyName);
            }
            return (short) parsedVersion;
        } catch (NumberFormatException exception) {
            throw new IllegalStateException(
                    "Configuration property must be a positive SMALLINT key version: "
                            + propertyName);
        }
    }

    private static Map<Short, byte[]> parseKeyRing(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Required configuration property is missing: " + propertyName);
        }

        Map<Short, byte[]> keysByVersion = new HashMap<>();
        for (String entry : value.split(";", -1)) {
            int separator = entry.indexOf('=');
            if (separator <= 0 || separator == entry.length() - 1) {
                throw malformedKeyRing(propertyName);
            }

            short version = parseRingVersion(entry.substring(0, separator), propertyName);
            String encodedKey = entry.substring(separator + 1);
            byte[] key;
            try {
                key = Base64.getDecoder().decode(encodedKey);
            } catch (IllegalArgumentException exception) {
                throw malformedKey(propertyName);
            }
            if (key.length != KEY_LENGTH_BYTES
                    || !Base64.getEncoder().encodeToString(key).equals(encodedKey)) {
                throw malformedKey(propertyName);
            }
            if (keysByVersion.putIfAbsent(version, key.clone()) != null) {
                throw malformedKeyRing(propertyName);
            }
        }

        return Map.copyOf(keysByVersion);
    }

    private static short parseRingVersion(String value, String propertyName) {
        if (!value.matches("[1-9][0-9]*")) {
            throw malformedKeyRing(propertyName);
        }

        try {
            int parsedVersion = Integer.parseInt(value);
            if (parsedVersion > MAX_KEY_VERSION) {
                throw malformedKeyRing(propertyName);
            }
            return (short) parsedVersion;
        } catch (NumberFormatException exception) {
            throw malformedKeyRing(propertyName);
        }
    }

    private static IllegalStateException malformedKeyRing(String propertyName) {
        return new IllegalStateException(
                "Configuration property must use version=Base64Key entries separated by semicolons: "
                        + propertyName);
    }

    private static IllegalStateException malformedKey(String propertyName) {
        return new IllegalStateException(
                "Each configured key must be canonical Base64 encoding of exactly "
                        + KEY_LENGTH_BYTES + " bytes: " + propertyName);
    }
}
