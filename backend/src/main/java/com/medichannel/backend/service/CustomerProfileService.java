package com.medichannel.backend.service;

import com.medichannel.backend.dto.CustomerProfileResponse;
import com.medichannel.backend.dto.CustomerProfileUpdateRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.UserRepository;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerProfileService {

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final EmailEncryptionService emailEncryptionService;
    private final EmailHmacService emailHmacService;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final NicHmacService nicHmacService;

    public CustomerProfileService(
            UserRepository userRepository,
            PatientRepository patientRepository,
            EmailEncryptionService emailEncryptionService,
            EmailHmacService emailHmacService,
            PersonalDataEncryptionService personalDataEncryptionService,
            NicHmacService nicHmacService) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.emailEncryptionService = Objects.requireNonNull(emailEncryptionService);
        this.emailHmacService = Objects.requireNonNull(emailHmacService);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.nicHmacService = Objects.requireNonNull(nicHmacService);
    }

    @Transactional(readOnly = true)
    public CustomerProfileResponse getProfile(Long authenticatedUserId) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");

        User user = loadActiveCustomerUser(authenticatedUserId);
        Patient patient = patientRepository.findByUserId(authenticatedUserId)
                .orElseThrow(ProfileNotFoundException::new);

        return new CustomerProfileResponse(
                decryptOrEmpty(patient.getFullNameCiphertext()),
                decryptOrEmpty(patient.getNicCiphertext()),
                decryptOrEmpty(patient.getDateOfBirthCiphertext()),
                decryptOrEmpty(patient.getGenderCiphertext()),
                decryptOrEmpty(patient.getPhoneCiphertext()),
                emailEncryptionService.decrypt(user.getEmailCiphertext()),
                decryptOrEmpty(patient.getAddressCiphertext()));
    }

    @Transactional
    public CustomerProfileResponse updateProfile(
            Long authenticatedUserId,
            CustomerProfileUpdateRequest request) {
        Objects.requireNonNull(authenticatedUserId, "Authenticated user ID must not be null");
        Objects.requireNonNull(request, "Profile update request must not be null");

        User user = loadActiveCustomerUser(authenticatedUserId);
        Patient patient = patientRepository.findByUserId(authenticatedUserId)
                .orElseThrow(ProfileNotFoundException::new);

        String fullName = requireNonBlank(request.fullName(), "Full name");
        String normalizedNic = requireNonBlank(request.nic(), "NIC").toUpperCase(Locale.ROOT);
        String dateOfBirth = requireNonBlank(request.dateOfBirth(), "Date of birth");
        String normalizedGender = requireNonBlank(request.gender(), "Gender").toUpperCase(Locale.ROOT);
        String phone = requireNonBlank(request.phone(), "Phone number");
        String normalizedEmail = requireNonBlank(request.email(), "Email").toLowerCase(Locale.ROOT);
        String address = requireNonBlank(request.address(), "Address");

        String newEmailHmac = emailHmacService.computeEmailHmac(normalizedEmail);
        userRepository.findByEmailHmac(newEmailHmac)
                .filter(existing -> !Objects.equals(existing.getId(), user.getId()))
                .ifPresent(existing -> {
                    throw new ProfileConflictException();
                });

        String newNicHmac = nicHmacService.computeNicHmac(normalizedNic);
        patientRepository.findByNicHmac(newNicHmac)
                .filter(existing -> !Objects.equals(existing.getId(), patient.getId()))
                .ifPresent(existing -> {
                    throw new ProfileConflictException();
                });

        user.setEmailCiphertext(emailEncryptionService.encrypt(normalizedEmail));
        user.setEmailHmac(newEmailHmac);
        user.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));

        patient.setFullNameCiphertext(personalDataEncryptionService.encrypt(fullName));
        patient.setNicCiphertext(personalDataEncryptionService.encrypt(normalizedNic));
        patient.setNicHmac(newNicHmac);
        patient.setDateOfBirthCiphertext(personalDataEncryptionService.encrypt(dateOfBirth));
        patient.setGenderCiphertext(personalDataEncryptionService.encrypt(normalizedGender));
        patient.setPhoneCiphertext(personalDataEncryptionService.encrypt(phone));
        patient.setAddressCiphertext(personalDataEncryptionService.encrypt(address));

        try {
            userRepository.saveAndFlush(user);
            patientRepository.saveAndFlush(patient);
        } catch (DataIntegrityViolationException exception) {
            if (isUniqueConstraintViolation(exception)) {
                throw new ProfileConflictException();
            }
            throw new ProfileUpdateException();
        }

        return new CustomerProfileResponse(
                fullName,
                normalizedNic,
                dateOfBirth,
                normalizedGender,
                phone,
                normalizedEmail,
                address);
    }

    private User loadActiveCustomerUser(Long authenticatedUserId) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(ProfileNotFoundException::new);

        if (user.getAccountStatus() != AccountStatus.ACTIVE
                || user.isLocked()
                || !CUSTOMER_ROLE.equals(user.getRole())) {
            throw new AccessDeniedException("Access denied");
        }
        return user;
    }

    private String decryptOrEmpty(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return "";
        }
        return personalDataEncryptionService.decrypt(ciphertext);
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    private static boolean isUniqueConstraintViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    public static final class ProfileNotFoundException extends RuntimeException {

        public ProfileNotFoundException() {
            super("Customer profile was not found");
        }
    }

    public static final class ProfileConflictException extends RuntimeException {

        public ProfileConflictException() {
            super("Profile could not be updated");
        }
    }

    public static final class ProfileUpdateException extends RuntimeException {

        public ProfileUpdateException() {
            super("Unable to update profile due to a data conflict");
        }
    }
}
