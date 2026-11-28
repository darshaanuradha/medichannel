package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.medichannel.backend.config.EmailHmacProperties;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.TestPropertySource;
import org.springframework.beans.factory.annotation.Autowired;

@SpringJUnitConfig(classes = {EmailHmacProperties.class, EmailHmacService.class})
@TestPropertySource(properties =
        "medichannel.security.email-hmac.key=synthetic-test-hmac-key-material-32-bytes")
class EmailHmacServiceTest {

    private static final String EXPECTED_FIRST_DIGEST =
            "f7bffcd80c5ab18c55e70712a0c0fb2628dc7c951746e045cfc67b31b2e67648";
    private static final String EXPECTED_SECOND_DIGEST =
            "23b0838d1359226b27624e2e67cd808da6a1fc2e523140285e2db10d39fa26dd";

    @Autowired
    private EmailHmacService emailHmacService;

    @Test
    void returnsDeterministicLowercaseHexDigest() {
        String firstDigest = emailHmacService.computeEmailHmac("synthetic.user@example.invalid");

        assertEquals(EXPECTED_FIRST_DIGEST, firstDigest);
        assertEquals(firstDigest, emailHmacService.computeEmailHmac("synthetic.user@example.invalid"));
        assertTrue(firstDigest.matches("[0-9a-f]{64}"));
    }

    @Test
    void trimsAndLowercasesEmailBeforeHashing() {
        assertEquals(
                EXPECTED_FIRST_DIGEST,
                emailHmacService.computeEmailHmac("  SYNTHETIC.USER@EXAMPLE.INVALID  "));
    }

    @Test
    void producesDifferentExpectedDigestsForDifferentEmails() {
        String firstDigest = emailHmacService.computeEmailHmac("synthetic.user@example.invalid");
        String secondDigest = emailHmacService.computeEmailHmac("another.user@example.invalid");

        assertEquals(EXPECTED_FIRST_DIGEST, firstDigest);
        assertEquals(EXPECTED_SECOND_DIGEST, secondDigest);
        assertNotEquals(firstDigest, secondDigest);
    }

    @Test
    void bindsTheApprovedEnvironmentVariableName() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource(
                            "test-environment",
                            Map.of("MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY",
                                    "synthetic-test-hmac-key-material-32-bytes")));
            context.register(EmailHmacProperties.class, EmailHmacService.class);
            context.refresh();

            EmailHmacService service = context.getBean(EmailHmacService.class);
            assertEquals(
                    EXPECTED_FIRST_DIGEST,
                    service.computeEmailHmac("synthetic.user@example.invalid"));
        }
    }

    @Test
    void failsSpringInitializationWhenKeyConfigurationIsMissing() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.register(EmailHmacProperties.class, EmailHmacService.class);
            BeanCreationException exception = assertThrows(BeanCreationException.class, context::refresh);

            assertTrue(exception.getRootCause() instanceof IllegalStateException);
            assertTrue(exception.getRootCause().getMessage().contains("medichannel.security.email-hmac.key"));
        }
    }

    @Test
    void rejectsKeyMaterialShorterThan32Bytes() {
        EmailHmacProperties properties = new EmailHmacProperties("short-test-key");

        assertThrows(IllegalStateException.class, () -> new EmailHmacService(properties));
    }
}
