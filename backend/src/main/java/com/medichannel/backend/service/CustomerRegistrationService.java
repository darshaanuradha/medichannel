package com.medichannel.backend.service;

import com.medichannel.backend.dto.RegistrationRequest;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.PatientRepository;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerRegistrationService {

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final UserCreationService userCreationService;
    private final PatientRepository patientRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final NicHmacService nicHmacService;

    public CustomerRegistrationService(
            UserCreationService userCreationService,
            PatientRepository patientRepository,
            PersonalDataEncryptionService personalDataEncryptionService,
            NicHmacService nicHmacService) {
        this.userCreationService = Objects.requireNonNull(userCreationService);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.personalDataEncryptionService = Objects.requireNonNull(personalDataEncryptionService);
        this.nicHmacService = Objects.requireNonNull(nicHmacService);
    }

    @Transactional
    public Patient registerCustomer(RegistrationRequest request) {
        Objects.requireNonNull(request, "Registration request must not be null");

        String fullName = requireNonBlank(request.fullName(), "Full name");
        String normalizedNic = requireNonBlank(request.nic(), "NIC").toUpperCase(Locale.ROOT);
        String dateOfBirth = requireNonBlank(request.dateOfBirth(), "Date of birth");
        String normalizedGender = requireNonBlank(request.gender(), "Gender").toUpperCase(Locale.ROOT);
        String phone = requireNonBlank(request.phone(), "Phone number");
        String address = requireNonBlank(request.address(), "Address");

        String nicHmac = nicHmacService.computeNicHmac(normalizedNic);
        if (patientRepository.findByNicHmac(nicHmac).isPresent()) {
            throw new DuplicateNicException();
        }

        User createdUser = userCreationService.createUser(
                request.email(), request.password(), CUSTOMER_ROLE);

        Patient patient = new Patient();
        patient.setUserId(createdUser.getId());
        patient.setFullNameCiphertext(personalDataEncryptionService.encrypt(fullName));
        patient.setNicCiphertext(personalDataEncryptionService.encrypt(normalizedNic));
        patient.setNicHmac(nicHmac);
        patient.setDateOfBirthCiphertext(personalDataEncryptionService.encrypt(dateOfBirth));
        patient.setGenderCiphertext(personalDataEncryptionService.encrypt(normalizedGender));
        patient.setPhoneCiphertext(personalDataEncryptionService.encrypt(phone));
        patient.setAddressCiphertext(personalDataEncryptionService.encrypt(address));

        try {
            return patientRepository.saveAndFlush(patient);
        } catch (DataIntegrityViolationException exception) {
            if (isUniqueConstraintViolation(exception)) {
                throw new DuplicateNicException();
            }
            throw new CustomerRegistrationException();
        }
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

    public static final class DuplicateNicException extends RuntimeException {

        public DuplicateNicException() {
            super("A patient with this NIC already exists");
        }
    }

    public static final class CustomerRegistrationException extends RuntimeException {

        public CustomerRegistrationException() {
            super("Unable to register customer due to a data conflict");
        }
    }
}
