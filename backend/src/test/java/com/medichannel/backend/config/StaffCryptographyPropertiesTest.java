package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.medichannel.backend.service.ActivationCodeHmacService;
import com.medichannel.backend.service.RateLimitPurpose;
import com.medichannel.backend.service.RateLimitScopeHmacService;
import com.medichannel.backend.service.StaffCryptographicKeySeparationValidator;
import com.medichannel.backend.service.StaffDisplayNameEncryptionService;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

class StaffCryptographyPropertiesTest {

    @Test
    void bindsDedicatedCanonicalEnvironmentVariablesForAllCryptoServices() {
        Map<String, Object> values = Map.of(
                "medichannel.security.email-encryption.key",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                "medichannel.security.email-hmac.key",
                "synthetic-email-hmac-key-material-at-least-32-bytes",
                "MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_ACTIVE_KEY_VERSION", "1",
                "MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_KEY_RING",
                "1=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
                "MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_ACTIVE_KEY_VERSION", "1",
                "MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_KEY_RING",
                "1=AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=",
                "MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_ACTIVE_KEY_VERSION", "1",
                "MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_KEY_RING",
                "1=AwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwM=");

        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("synthetic-crypto-test", values));
            context.register(
                    StaffActivationHmacProperties.class,
                    ActivationCodeHmacService.class,
                    StaffDisplayNameEncryptionProperties.class,
                    StaffDisplayNameEncryptionService.class,
                    RateLimitScopeHmacProperties.class,
                    RateLimitScopeHmacService.class,
                    EmailEncryptionProperties.class,
                    EmailHmacProperties.class,
                    StaffCryptographicKeySeparationValidator.class);
            context.refresh();

            assertEquals(
                    32,
                    context.getBean(ActivationCodeHmacService.class)
                            .computeForActiveKey("synthetic-code").digest().length);
            assertNotNull(context.getBean(StaffDisplayNameEncryptionService.class)
                    .encrypt(1L, "Synthetic Name"));
            assertEquals(
                    32,
                    context.getBean(RateLimitScopeHmacService.class)
                            .computeForActiveKey(
                                    RateLimitPurpose.ACTIVATION_ATTEMPT,
                                    "synthetic-scope").digest().length);
        }
    }

    @Test
    void rejectsKeyMaterialReusedAcrossCryptographicPurposes() {
        byte[] keyBytes = new byte[32];
        Arrays.fill(keyBytes, (byte) 41);
        String reusedKey = Base64.getEncoder().encodeToString(keyBytes);

        assertThrows(
                IllegalStateException.class,
                () -> new StaffCryptographicKeySeparationValidator(
                        new StaffActivationHmacProperties("1", "1=" + reusedKey),
                        new StaffDisplayNameEncryptionProperties("1", "1=" + reusedKey),
                        new RateLimitScopeHmacProperties("1", "1=" + reusedKey),
                        new EmailEncryptionProperties(reusedKey),
                        new EmailHmacProperties("synthetic-distinct-email-hmac-key-material")));
    }

    @Test
    void rejectsARepeatedKeyAcrossVersionsOfOnePurpose() {
        String repeatedKey = syntheticKey((byte) 42);

        assertThrows(
                IllegalStateException.class,
                () -> new StaffCryptographicKeySeparationValidator(
                        new StaffActivationHmacProperties(
                                "1",
                                "1=" + repeatedKey + ";2=" + repeatedKey),
                        new StaffDisplayNameEncryptionProperties(
                                "1", "1=" + syntheticKey((byte) 43)),
                        new RateLimitScopeHmacProperties(
                                "1", "1=" + syntheticKey((byte) 44)),
                        new EmailEncryptionProperties(syntheticKey((byte) 45)),
                        new EmailHmacProperties(
                                "synthetic-distinct-email-hmac-key-material")));
    }

    private static String syntheticKey(byte value) {
        byte[] keyBytes = new byte[32];
        Arrays.fill(keyBytes, value);
        return Base64.getEncoder().encodeToString(keyBytes);
    }
}
