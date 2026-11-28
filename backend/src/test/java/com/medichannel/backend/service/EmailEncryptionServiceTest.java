package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.medichannel.backend.config.EmailEncryptionProperties;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

class EmailEncryptionServiceTest {

    private static final String KEY =
            Base64.getEncoder().encodeToString(new byte[32]);

    private final EmailEncryptionService encryptionService = createService(KEY);

    @Test
    void encryptsAndDecryptsPlaintext() {
        String envelope = encryptionService.encrypt("synthetic.user@example.invalid");

        assertTrue(envelope.startsWith("v1:"));
        assertEquals(
                "synthetic.user@example.invalid",
                encryptionService.decrypt(envelope));
    }

    @Test
    void usesDifferentNoncesAndCiphertextsForRepeatedEncryption() {
        String first = encryptionService.encrypt("synthetic.user@example.invalid");
        String second = encryptionService.encrypt("synthetic.user@example.invalid");
        String[] firstParts = first.split(":");
        String[] secondParts = second.split(":");

        assertNotEquals(firstParts[1], secondParts[1]);
        assertNotEquals(firstParts[2], secondParts[2]);
    }

    @Test
    void rejectsDecryptionWithAnotherKey() {
        byte[] wrongKey = new byte[32];
        Arrays.fill(wrongKey, (byte) 1);
        EmailEncryptionService anotherKeyService = createService(
                Base64.getEncoder().encodeToString(wrongKey));
        String envelope = encryptionService.encrypt("synthetic.user@example.invalid");

        assertThrows(IllegalArgumentException.class, () -> anotherKeyService.decrypt(envelope));
    }

    @Test
    void rejectsTamperedCiphertext() {
        String envelope = encryptionService.encrypt("synthetic.user@example.invalid");

        assertThrows(
                IllegalArgumentException.class,
                () -> encryptionService.decrypt(tamperBase64Part(envelope, 2)));
    }

    @Test
    void rejectsTamperedNonce() {
        String envelope = encryptionService.encrypt("synthetic.user@example.invalid");

        assertThrows(
                IllegalArgumentException.class,
                () -> encryptionService.decrypt(tamperBase64Part(envelope, 1)));
    }

    @Test
    void rejectsUnsupportedVersion() {
        String envelope = encryptionService.encrypt("synthetic.user@example.invalid");

        assertThrows(
                IllegalArgumentException.class,
                () -> encryptionService.decrypt(envelope.replaceFirst("^v1:", "v2:")));
    }

    @Test
    void rejectsMalformedEnvelopes() {
        assertThrows(
                IllegalArgumentException.class,
                () -> encryptionService.decrypt("v1:only-two-parts"));
        assertThrows(
                IllegalArgumentException.class,
                () -> encryptionService.decrypt("v1:not-base64:also-not-base64"));
        assertThrows(
                IllegalArgumentException.class,
                () -> encryptionService.decrypt(
                        "v1:" + Base64.getEncoder().encodeToString(new byte[11]) + ":"
                                + Base64.getEncoder().encodeToString(new byte[16])));
    }

    @Test
    void supportsEmptyAndUnicodePlaintext() {
        String emptyEnvelope = encryptionService.encrypt("");
        String unicode = "MediChannel – සංවේදී දත්ත – 🩺";
        String unicodeEnvelope = encryptionService.encrypt(unicode);

        assertEquals("", encryptionService.decrypt(emptyEnvelope));
        assertEquals(unicode, encryptionService.decrypt(unicodeEnvelope));
    }

    @Test
    void readsTheApprovedEnvironmentVariableName() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource(
                            "test-environment",
                            Map.of("MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY", KEY)));
            context.register(EmailEncryptionProperties.class, EmailEncryptionService.class);
            context.refresh();

            EmailEncryptionService service = context.getBean(EmailEncryptionService.class);
            String envelope = service.encrypt("synthetic.user@example.invalid");

            assertEquals(
                    "synthetic.user@example.invalid",
                    service.decrypt(envelope));
        }
    }

    @Test
    void failsSpringInitializationWhenKeyConfigurationIsMissing() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.register(EmailEncryptionProperties.class, EmailEncryptionService.class);
            BeanCreationException exception = assertThrows(BeanCreationException.class, context::refresh);

            assertTrue(exception.getRootCause() instanceof IllegalStateException);
            assertTrue(
                    exception.getRootCause().getMessage()
                            .contains("medichannel.security.email-encryption.key"));
        }
    }

    @Test
    void rejectsMalformedAndWrongLengthKeyConfiguration() {
        assertThrows(
                IllegalStateException.class,
                () -> createService("not-base64!"));
        assertThrows(
                IllegalStateException.class,
                () -> createService(
                        Base64.getEncoder().encodeToString(new byte[31])));
    }

    private static EmailEncryptionService createService(String key) {
        return new EmailEncryptionService(new EmailEncryptionProperties(key));
    }

    private static String tamperBase64Part(String envelope, int partIndex) {
        String[] parts = envelope.split(":");
        byte[] part = Base64.getDecoder().decode(parts[partIndex]);
        part[0] = (byte) (part[0] ^ 1);
        parts[partIndex] = Base64.getEncoder().encodeToString(part);
        return String.join(":", parts);
    }
}
