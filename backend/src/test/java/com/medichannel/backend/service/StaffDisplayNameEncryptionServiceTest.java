package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.medichannel.backend.config.StaffDisplayNameEncryptionProperties;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class StaffDisplayNameEncryptionServiceTest {

    private static final long SYNTHETIC_USER_ID = 101L;
    private static final String SYNTHETIC_NAME = "Synthetic Staff Member";

    @Test
    void encryptsAndDecryptsDisplayNameForBoundUser() {
        StaffDisplayNameEncryptionService service = service(
                "1", CryptoTestKeys.entry(1, (byte) 31));

        String envelope = service.encrypt(SYNTHETIC_USER_ID, SYNTHETIC_NAME);

        assertEquals(SYNTHETIC_NAME, service.decrypt(SYNTHETIC_USER_ID, envelope));
        assertEquals(3, envelope.split(":", -1).length);
        assertEquals("v1", envelope.substring(0, envelope.indexOf(':')));
    }

    @Test
    void usesFreshNonceForEachEncryptionOfSameName() {
        StaffDisplayNameEncryptionService service = service(
                "1", CryptoTestKeys.entry(1, (byte) 32));

        String first = service.encrypt(SYNTHETIC_USER_ID, SYNTHETIC_NAME);
        String second = service.encrypt(SYNTHETIC_USER_ID, SYNTHETIC_NAME);

        assertNotEquals(first, second);
        assertNotEquals(first.split(":")[1], second.split(":")[1]);
    }

    @Test
    void rejectsTamperedCiphertextAndCiphertextBoundToAnotherUser() {
        StaffDisplayNameEncryptionService service = service(
                "1", CryptoTestKeys.entry(1, (byte) 33));
        String envelope = service.encrypt(SYNTHETIC_USER_ID, SYNTHETIC_NAME);
        String[] parts = envelope.split(":");
        byte[] ciphertextAndTag = Base64.getDecoder().decode(parts[2]);
        ciphertextAndTag[ciphertextAndTag.length - 1] ^= 1;
        String tampered = parts[0] + ":" + parts[1] + ":"
                + Base64.getEncoder().encodeToString(ciphertextAndTag);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.decrypt(SYNTHETIC_USER_ID, tampered));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.decrypt(SYNTHETIC_USER_ID + 1, envelope));
    }

    @Test
    void retainsOlderKeyForDecryptionAfterActiveVersionRotates() {
        StaffDisplayNameEncryptionService oldService = service(
                "1", CryptoTestKeys.entry(1, (byte) 34));
        String oldEnvelope = oldService.encrypt(SYNTHETIC_USER_ID, SYNTHETIC_NAME);

        StaffDisplayNameEncryptionService rotatedService = service(
                "2",
                CryptoTestKeys.entry(1, (byte) 34) + ";"
                        + CryptoTestKeys.entry(2, (byte) 35));

        assertEquals(SYNTHETIC_NAME, rotatedService.decrypt(SYNTHETIC_USER_ID, oldEnvelope));
        assertEquals("v2", rotatedService.encrypt(SYNTHETIC_USER_ID, SYNTHETIC_NAME)
                .substring(0, 2));
    }

    @Test
    void rejectsWrongKeyVersionWrongKeyAndMalformedEnvelope() {
        StaffDisplayNameEncryptionService service = service(
                "1", CryptoTestKeys.entry(1, (byte) 36));
        String envelope = service.encrypt(SYNTHETIC_USER_ID, SYNTHETIC_NAME);
        StaffDisplayNameEncryptionService wrongKeyService = service(
                "1", CryptoTestKeys.entry(1, (byte) 37));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.decrypt(SYNTHETIC_USER_ID, envelope.replaceFirst("^v1:", "v2:")));
        assertThrows(
                IllegalArgumentException.class,
                () -> wrongKeyService.decrypt(SYNTHETIC_USER_ID, envelope));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.decrypt(SYNTHETIC_USER_ID, "v1:bad:envelope"));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.decrypt(SYNTHETIC_USER_ID, "v1::AA=="));
        assertThrows(
                IllegalStateException.class,
                () -> service("1", "1=" + Base64.getEncoder()
                        .encodeToString(new byte[31])));
    }

    private static StaffDisplayNameEncryptionService service(
            String activeVersion,
            String keyRing) {
        return new StaffDisplayNameEncryptionService(
                new StaffDisplayNameEncryptionProperties(activeVersion, keyRing));
    }
}
