package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.medichannel.backend.config.EmailHmacProperties;
import org.junit.jupiter.api.Test;

class NicHmacServiceTest {

    private static final String VALID_KEY = "synthetic-nic-hmac-key-material-32-bytes";

    @Test
    void normalizesNicCaseAndWhitespaceBeforeComputingHmac() {
        NicHmacService service = new NicHmacService(new EmailHmacProperties(VALID_KEY));

        String lowercase = service.computeNicHmac("  912345678v  ");
        String uppercase = service.computeNicHmac("912345678V");

        assertEquals(uppercase, lowercase);
        assertTrue(uppercase.matches("[0-9a-f]{64}"));
    }

    @Test
    void domainSeparatesNicHmacFromEmailHmacWhenSharingKey() {
        EmailHmacProperties properties = new EmailHmacProperties(VALID_KEY);
        NicHmacService nicHmacService = new NicHmacService(properties);
        EmailHmacService emailHmacService = new EmailHmacService(properties);

        String sharedInput = "199123456789";

        assertNotEquals(
                emailHmacService.computeEmailHmac(sharedInput),
                nicHmacService.computeNicHmac(sharedInput));
    }

    @Test
    void rejectsNullOrBlankNic() {
        NicHmacService service = new NicHmacService(new EmailHmacProperties(VALID_KEY));

        assertThrows(IllegalArgumentException.class, () -> service.computeNicHmac(null));
        assertThrows(IllegalArgumentException.class, () -> service.computeNicHmac("   "));
    }

    @Test
    void rejectsMissingOrShortHmacKey() {
        assertThrows(
                IllegalStateException.class,
                () -> new NicHmacService(new EmailHmacProperties("")));
        assertThrows(
                IllegalStateException.class,
                () -> new NicHmacService(new EmailHmacProperties("too-short-key")));
    }
}
