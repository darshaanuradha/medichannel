package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(PasswordEncoderConfig.class)
class PasswordEncoderConfigTest {

    private static final String PASSWORD = "synthetic-password-for-test";

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void encodesPasswordAsNonEmptyHashDifferentFromRawPassword() {
        String encodedPassword = passwordEncoder.encode(PASSWORD);

        assertNotNull(encodedPassword);
        assertFalse(encodedPassword.isEmpty());
        assertNotEquals(PASSWORD, encodedPassword);
    }

    @Test
    void matchesCorrectPassword() {
        String encodedPassword = passwordEncoder.encode(PASSWORD);

        assertTrue(passwordEncoder.matches(PASSWORD, encodedPassword));
    }

    @Test
    void rejectsWrongPassword() {
        String encodedPassword = passwordEncoder.encode(PASSWORD);

        assertFalse(passwordEncoder.matches("wrong-password", encodedPassword));
    }

    @Test
    void usesDifferentSaltsForRepeatedEncodings() {
        String firstEncoding = passwordEncoder.encode(PASSWORD);
        String secondEncoding = passwordEncoder.encode(PASSWORD);

        assertNotEquals(firstEncoding, secondEncoding);
    }
}
