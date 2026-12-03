package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.medichannel.backend.config.RateLimitScopeHmacProperties;
import org.junit.jupiter.api.Test;

class RateLimitScopeHmacServiceTest {

    @Test
    void producesDeterministicDigestForTheSameScopeAndKey() {
        RateLimitScopeHmacService service = service(
                "1", CryptoTestKeys.entry(1, (byte) 21));

        VersionedDigest first = service.computeForActiveKey(
                RateLimitPurpose.ADMIN_STAFF_CREATE, "synthetic-admin-target");
        VersionedDigest second = service.computeForActiveKey(
                RateLimitPurpose.ADMIN_STAFF_CREATE, "synthetic-admin-target");

        assertArrayEquals(first.digest(), second.digest());
        assertEquals(32, first.digest().length);
    }

    @Test
    void separatesPurposesEvenWhenTheScopeAndKeyAreIdentical() {
        RateLimitScopeHmacService service = service(
                "1", CryptoTestKeys.entry(1, (byte) 22));

        byte[] createDigest = service.computeForActiveKey(
                RateLimitPurpose.ADMIN_STAFF_CREATE, "synthetic-scope").digest();
        byte[] reissueDigest = service.computeForActiveKey(
                RateLimitPurpose.ADMIN_ACTIVATION_REISSUE, "synthetic-scope").digest();

        assertFalse(java.util.Arrays.equals(createDigest, reissueDigest));
    }

    @Test
    void selectsConfiguredKeyVersionAndSupportsRetainedVersions() {
        RateLimitScopeHmacService service = service(
                "2",
                CryptoTestKeys.entry(1, (byte) 23) + ";"
                        + CryptoTestKeys.entry(2, (byte) 24));

        VersionedDigest activeDigest = service.computeForActiveKey(
                RateLimitPurpose.ACTIVATION_ATTEMPT, "127.0.0.1");
        byte[] oldDigest = service.computeForKeyVersion(
                (short) 1, RateLimitPurpose.ACTIVATION_ATTEMPT, "127.0.0.1");

        assertEquals(2, activeDigest.keyVersion());
        assertFalse(java.util.Arrays.equals(activeDigest.digest(), oldDigest));
    }

    @Test
    void rejectsMissingMalformedAndIncorrectlySizedKeyConfiguration() {
        assertThrows(
                IllegalStateException.class,
                () -> service("1", ""));
        assertThrows(
                IllegalStateException.class,
                () -> service("1", "1=not-base64"));
        assertThrows(
                IllegalStateException.class,
                () -> service("1", "1=" + java.util.Base64.getEncoder()
                        .encodeToString(new byte[31])));
        assertThrows(
                IllegalStateException.class,
                () -> service("1", CryptoTestKeys.entry(2, (byte) 25)));
    }

    private static RateLimitScopeHmacService service(String activeVersion, String keyRing) {
        return new RateLimitScopeHmacService(
                new RateLimitScopeHmacProperties(activeVersion, keyRing));
    }

}
