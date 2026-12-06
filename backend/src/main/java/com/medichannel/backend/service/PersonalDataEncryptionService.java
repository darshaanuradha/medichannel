package com.medichannel.backend.service;

import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class PersonalDataEncryptionService {

    private final EmailEncryptionService emailEncryptionService;

    public PersonalDataEncryptionService(EmailEncryptionService emailEncryptionService) {
        this.emailEncryptionService = Objects.requireNonNull(
                emailEncryptionService, "Email encryption service must not be null");
    }

    public String encrypt(String plaintext) {
        Objects.requireNonNull(plaintext, "Personal data plaintext must not be null");
        return emailEncryptionService.encrypt(plaintext);
    }

    public String decrypt(String envelope) {
        Objects.requireNonNull(envelope, "Personal data ciphertext envelope must not be null");
        return emailEncryptionService.decrypt(envelope);
    }
}
