package com.medichannel.backend.service;

import java.util.Base64;

final class CryptoTestKeys {

    private CryptoTestKeys() {
    }

    static String key(byte value) {
        byte[] bytes = new byte[32];
        java.util.Arrays.fill(bytes, value);
        return Base64.getEncoder().encodeToString(bytes);
    }

    static String entry(int version, byte value) {
        return version + "=" + key(value);
    }
}
