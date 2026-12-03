package com.medichannel.backend.service;

public record VersionedDigest(short keyVersion, byte[] digest) {

    public VersionedDigest {
        if (keyVersion <= 0) {
            throw new IllegalArgumentException("Key version must be positive");
        }
        if (digest == null || digest.length != 32) {
            throw new IllegalArgumentException("Digest must contain exactly 32 bytes");
        }
        digest = digest.clone();
    }

    @Override
    public byte[] digest() {
        return digest.clone();
    }
}
