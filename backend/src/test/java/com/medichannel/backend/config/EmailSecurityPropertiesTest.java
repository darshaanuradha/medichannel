package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

class EmailSecurityPropertiesTest {

    @Test
    void encryptionPropertiesAcceptTheCanonicalEnvironmentVariable() {
        EmailEncryptionProperties properties = load(
                EmailEncryptionProperties.class,
                Map.of("MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY", "synthetic-canonical-key"));

        assertEquals("synthetic-canonical-key", properties.getKey());
    }

    @Test
    void encryptionPropertiesRetainTheLegacyEnvironmentVariableAlias() {
        EmailEncryptionProperties properties = load(
                EmailEncryptionProperties.class,
                Map.of("MEDICCHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY", "synthetic-legacy-key"));

        assertEquals("synthetic-legacy-key", properties.getKey());
    }

    @Test
    void hmacPropertiesAcceptTheCanonicalEnvironmentVariable() {
        EmailHmacProperties properties = load(
                EmailHmacProperties.class,
                Map.of("MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY", "synthetic-canonical-key"));

        assertEquals("synthetic-canonical-key", properties.getKey());
    }

    @Test
    void hmacPropertiesRetainTheLegacyEnvironmentVariableAlias() {
        EmailHmacProperties properties = load(
                EmailHmacProperties.class,
                Map.of("MEDICCHANNEL_SECURITY_EMAIL_HMAC_KEY", "synthetic-legacy-key"));

        assertEquals("synthetic-legacy-key", properties.getKey());
    }

    private static <T> T load(Class<T> propertiesClass, Map<String, Object> values) {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource("synthetic-test", values));
            context.registerBean(propertiesClass);
            context.refresh();
            return context.getBean(propertiesClass);
        }
    }
}
