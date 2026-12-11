package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medichannel.backend.config.ClinicalEncryptionProperties;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class ClinicalEncryptionServiceTest {

    private static final String CONTEXT = "consultation:1:diagnosis";

    @Test
    void roundTripsTextAndNeverStoresPlaintext() {
        ClinicalEncryptionService service = service(newKey());

        String envelope = service.encrypt("Chest pain, prescribed rest", CONTEXT);

        assertThat(envelope).startsWith("v2:").doesNotContain("Chest pain");
        assertThat(service.decrypt(envelope, CONTEXT)).isEqualTo("Chest pain, prescribed rest");
    }

    @Test
    void sameTextGivesDifferentEnvelopesEachTime() {
        ClinicalEncryptionService service = service(newKey());

        assertThat(service.encrypt("same", CONTEXT)).isNotEqualTo(service.encrypt("same", CONTEXT));
    }

    @Test
    void wrongKeyCannotDecrypt() {
        String envelope = service(newKey()).encrypt("secret note", CONTEXT);
        ClinicalEncryptionService otherKey = service(newKey());

        assertThatThrownBy(() -> otherKey.decrypt(envelope, CONTEXT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tamperedEnvelopeIsRejected() {
        ClinicalEncryptionService service = service(newKey());
        String envelope = service.encrypt("secret note", CONTEXT);
        String[] parts = envelope.split(":");
        byte[] sealed = Base64.getDecoder().decode(parts[2]);
        sealed[0] ^= 0x01;
        String tampered = parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(sealed);

        assertThatThrownBy(() -> service.decrypt(tampered, CONTEXT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingOrWrongSizeKeyFailsAtStartup() {
        assertThatThrownBy(() -> service(""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("medichannel.security.clinical-encryption.key");
        assertThatThrownBy(() -> service(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void valueDecryptsOnlyInTheContextItWasWrittenFor() {
        ClinicalEncryptionService service = service(newKey());
        String envelope = service.encrypt("diagnosis A", "consultation:1:diagnosis");

        assertThatThrownBy(() -> service.decrypt(envelope, "consultation:2:diagnosis"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.decrypt(envelope, "consultation:1:prescription"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blankContextIsRejected() {
        ClinicalEncryptionService service = service(newKey());

        assertThatThrownBy(() -> service.encrypt("x", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static ClinicalEncryptionService service(String base64Key) {
        return new ClinicalEncryptionService(new ClinicalEncryptionProperties(base64Key));
    }

    private static String newKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
