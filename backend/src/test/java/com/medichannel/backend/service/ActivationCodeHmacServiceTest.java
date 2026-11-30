package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.medichannel.backend.config.RateLimitScopeHmacProperties;
import com.medichannel.backend.config.StaffActivationHmacProperties;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class ActivationCodeHmacServiceTest {

    private static final String SYNTHETIC_CODE = "synthetic-activation-code";

    @Test
    void producesDeterministicFixedLengthDigestForSameCodeAndKey() {
        ActivationCodeHmacService service = service("1", CryptoTestKeys.entry(1, (byte) 11));

        VersionedDigest first = service.computeForActiveKey(SYNTHETIC_CODE);
        VersionedDigest second = service.computeForActiveKey(SYNTHETIC_CODE);

        assertArrayEquals(first.digest(), second.digest());
        assertEquals(32, first.digest().length);
    }

    @Test
    void matchesIndependentSyntheticHmacSha256KnownAnswer() {
        ActivationCodeHmacService service = service(
                "1", CryptoTestKeys.entry(1, (byte) 13));

        assertEquals(
                "4aa02757e8e83215ddcca08aa88d7f8e66f069529c3f45810c97e4b9483091b2",
                HexFormat.of().formatHex(
                        service.computeForActiveKey(SYNTHETIC_CODE).digest()));
    }

    @Test
    void differentCodesAndPurposesProduceDifferentDigests() {
        String keyRing = CryptoTestKeys.entry(1, (byte) 12);
        ActivationCodeHmacService activationService = service("1", keyRing);
        RateLimitScopeHmacService rateLimitService = new RateLimitScopeHmacService(
                new RateLimitScopeHmacProperties("1", keyRing));

        assertFalse(java.util.Arrays.equals(
                activationService.computeForActiveKey(SYNTHETIC_CODE).digest(),
                activationService.computeForActiveKey("another-synthetic-code").digest()));
        assertFalse(java.util.Arrays.equals(
                activationService.computeForActiveKey(SYNTHETIC_CODE).digest(),
                rateLimitService.computeForActiveKey(
                        RateLimitPurpose.ACTIVATION_ATTEMPT, SYNTHETIC_CODE).digest()));
    }

    @Test
    void selectsActiveVersionAndCanVerifyUsingAnOlderConfiguredVersion() {
        ActivationCodeHmacService service = service(
                "2",
                CryptoTestKeys.entry(1, (byte) 13) + ";"
                        + CryptoTestKeys.entry(2, (byte) 14));

        VersionedDigest activeDigest = service.computeForActiveKey(SYNTHETIC_CODE);
        byte[] oldVersionDigest = service.computeForKeyVersion((short) 1, SYNTHETIC_CODE);

        assertEquals(2, activeDigest.keyVersion());
        assertFalse(java.util.Arrays.equals(activeDigest.digest(), oldVersionDigest));
        assertTrue(service.verify((short) 1, SYNTHETIC_CODE, oldVersionDigest));
    }

    @Test
    void verificationRejectsWrongCodeAndWrongDigestLength() {
        ActivationCodeHmacService service = service("1", CryptoTestKeys.entry(1, (byte) 15));
        byte[] digest = service.computeForActiveKey(SYNTHETIC_CODE).digest();

        assertTrue(service.verify((short) 1, SYNTHETIC_CODE, digest));
        assertFalse(service.verify((short) 1, "wrong-synthetic-code", digest));
        assertFalse(service.verify((short) 1, SYNTHETIC_CODE, new byte[31]));
    }

    @Test
    void rejectsMissingMalformedAndIncorrectlySizedKeyConfiguration() {
        assertThrows(
                IllegalStateException.class,
                () -> service("", CryptoTestKeys.entry(1, (byte) 16)));
        assertThrows(
                IllegalStateException.class,
                () -> service("1", "1=not-base64"));
        assertThrows(
                IllegalStateException.class,
                () -> service("1", "1=" + java.util.Base64.getEncoder()
                        .encodeToString(new byte[31])));
        assertThrows(
                IllegalStateException.class,
                () -> service("2", CryptoTestKeys.entry(1, (byte) 16)));
        assertThrows(
                IllegalStateException.class,
                () -> service(
                        "1",
                        CryptoTestKeys.entry(1, (byte) 16) + ";"
                                + CryptoTestKeys.entry(1, (byte) 17)));
    }

    private static ActivationCodeHmacService service(String activeVersion, String keyRing) {
        return new ActivationCodeHmacService(
                new StaffActivationHmacProperties(activeVersion, keyRing));
    }
}
