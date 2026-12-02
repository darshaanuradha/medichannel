package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medichannel.backend.config.ClinicalEncryptionProperties;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class ClinicalEncryptionServiceTest {

    @Test
    void roundTripsTextAndNeverStoresPlaintext() {
        ClinicalEncryptionService service = service(newKey());

        String envelope = service.encrypt("Chest pain, prescribed rest");

        assertThat(envelope).startsWith("v1:").doesNotContain("Chest pain");
        assertThat(service.decrypt(envelope)).isEqualTo("Chest pain, prescribed rest");
    }

    @Test
    void sameTextGivesDifferentEnvelopesEachTime() {
        ClinicalEncryptionService service = service(newKey());

        assertThat(service.encrypt("same")).isNotEqualTo(service.encrypt("same"));
    }

    @Test
    void wrongKeyCannotDecrypt() {
        String envelope = service(newKey()).encrypt("secret note");
        ClinicalEncryptionService otherKey = service(newKey());

        assertThatThrownBy(() -> otherKey.decrypt(envelope))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tamperedEnvelopeIsRejected() {
        ClinicalEncryptionService service = service(newKey());
        String envelope = service.encrypt("secret note");
        String[] parts = envelope.split(":");
        byte[] sealed = Base64.getDecoder().decode(parts[2]);
        sealed[0] ^= 0x01;
        String tampered = parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(sealed);

        assertThatThrownBy(() -> service.decrypt(tampered))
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

    private static ClinicalEncryptionService service(String base64Key) {
        return new ClinicalEncryptionService(new ClinicalEncryptionProperties(base64Key));
    }

    private static String newKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
