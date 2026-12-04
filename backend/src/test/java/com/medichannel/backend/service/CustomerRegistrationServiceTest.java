package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.config.EmailHmacProperties;
import com.medichannel.backend.dto.RegistrationRequest;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.repository.PatientRepository;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

class CustomerRegistrationServiceTest {

    private static final String ENCRYPTION_KEY =
            Base64.getEncoder().encodeToString(new byte[32]);
    private static final String HMAC_KEY =
            "synthetic-customer-registration-hmac-key-material";

    private UserCreationService userCreationService;
    private PatientRepository patientRepository;
    private PersonalDataEncryptionService personalDataEncryptionService;
    private NicHmacService nicHmacService;
    private CustomerRegistrationService customerRegistrationService;

    @BeforeEach
    void setUp() {
        userCreationService = mock(UserCreationService.class);
        patientRepository = mock(PatientRepository.class);
        EmailEncryptionService emailEncryptionService =
                new EmailEncryptionService(new EmailEncryptionProperties(ENCRYPTION_KEY));
        personalDataEncryptionService = new PersonalDataEncryptionService(emailEncryptionService);
        nicHmacService = new NicHmacService(new EmailHmacProperties(HMAC_KEY));
        customerRegistrationService = new CustomerRegistrationService(
                userCreationService,
                patientRepository,
                personalDataEncryptionService,
                nicHmacService);

        when(patientRepository.findByNicHmac(any())).thenReturn(Optional.empty());
        when(patientRepository.saveAndFlush(any(Patient.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsCustomerUserAndEncryptedPatientAtomically() {
        User createdUser = new User();
        createdUser.setRole("CUSTOMER");
        RegistrationRequest request = validRequest("  912345678v ");
        when(userCreationService.createUser(
                        "synthetic.customer@example.invalid",
                        "Synthetic-Password1",
                        "CUSTOMER"))
                .thenReturn(createdUser);

        Patient patient = customerRegistrationService.registerCustomer(request);

        assertSame(createdUser, patient.getUser());
        assertTrue(patient.getFullNameCiphertext().startsWith("v1:"));
        assertTrue(patient.getNicCiphertext().startsWith("v1:"));
        assertTrue(patient.getDateOfBirthCiphertext().startsWith("v1:"));
        assertTrue(patient.getGenderCiphertext().startsWith("v1:"));
        assertTrue(patient.getPhoneCiphertext().startsWith("v1:"));
        assertTrue(patient.getAddressCiphertext().startsWith("v1:"));

        assertNotEquals("Synthetic Patient", patient.getFullNameCiphertext());
        assertNotEquals("912345678V", patient.getNicCiphertext());
        assertNotEquals("1991-05-14", patient.getDateOfBirthCiphertext());
        assertNotEquals("FEMALE", patient.getGenderCiphertext());
        assertNotEquals("0771234567", patient.getPhoneCiphertext());
        assertNotEquals("123 Synthetic Road, Colombo", patient.getAddressCiphertext());

        assertEquals(
                "Synthetic Patient",
                personalDataEncryptionService.decrypt(patient.getFullNameCiphertext()));
        assertEquals(
                "912345678V",
                personalDataEncryptionService.decrypt(patient.getNicCiphertext()));
        assertEquals(
                "1991-05-14",
                personalDataEncryptionService.decrypt(patient.getDateOfBirthCiphertext()));
        assertEquals(
                "FEMALE",
                personalDataEncryptionService.decrypt(patient.getGenderCiphertext()));
        assertEquals(
                "0771234567",
                personalDataEncryptionService.decrypt(patient.getPhoneCiphertext()));
        assertEquals(
                "123 Synthetic Road, Colombo",
                personalDataEncryptionService.decrypt(patient.getAddressCiphertext()));

        assertEquals(nicHmacService.computeNicHmac("912345678V"), patient.getNicHmac());
        verify(userCreationService)
                .createUser("synthetic.customer@example.invalid", "Synthetic-Password1", "CUSTOMER");
        verify(patientRepository).saveAndFlush(patient);
    }

    @Test
    void usesFreshRandomNonceForRepeatedEncryptionOfSameValues() {
        User createdUser = new User();
        when(userCreationService.createUser(any(), any(), any())).thenReturn(createdUser);

        Patient first = customerRegistrationService.registerCustomer(validRequest("199123456789"));
        Patient second = customerRegistrationService.registerCustomer(validRequest("199123456789"));

        assertNotEquals(first.getFullNameCiphertext(), second.getFullNameCiphertext());
        assertNotEquals(first.getNicCiphertext(), second.getNicCiphertext());
        assertNotEquals(first.getPhoneCiphertext(), second.getPhoneCiphertext());
        assertEquals(first.getNicHmac(), second.getNicHmac());
    }

    @Test
    void rejectsDuplicateNicBeforeCreatingUser() {
        String expectedHmac = nicHmacService.computeNicHmac("912345678V");
        when(patientRepository.findByNicHmac(expectedHmac)).thenReturn(Optional.of(new Patient()));

        assertThrows(
                CustomerRegistrationService.DuplicateNicException.class,
                () -> customerRegistrationService.registerCustomer(validRequest("912345678v")));

        verify(userCreationService, never()).createUser(any(), any(), any());
        verify(patientRepository, never()).saveAndFlush(any());
    }

    @Test
    void translatesConcurrentUniqueNicViolationWithoutExposingPersistenceDetails() {
        when(userCreationService.createUser(any(), any(), any())).thenReturn(new User());
        when(patientRepository.saveAndFlush(any(Patient.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "sensitive db detail",
                        new SQLException("sensitive db detail", "23505")));

        CustomerRegistrationService.DuplicateNicException exception = assertThrows(
                CustomerRegistrationService.DuplicateNicException.class,
                () -> customerRegistrationService.registerCustomer(validRequest("199123456789")));

        assertEquals("A patient with this NIC already exists", exception.getMessage());
    }

    @Test
    void translatesNonUniquePersistenceFailureIntoSafeRegistrationException() {
        when(userCreationService.createUser(any(), any(), any())).thenReturn(new User());
        when(patientRepository.saveAndFlush(any(Patient.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "sensitive db detail",
                        new SQLException("sensitive db detail", "23503")));

        CustomerRegistrationService.CustomerRegistrationException exception = assertThrows(
                CustomerRegistrationService.CustomerRegistrationException.class,
                () -> customerRegistrationService.registerCustomer(validRequest("199123456789")));

        assertEquals("Unable to register customer due to a data conflict", exception.getMessage());
    }

    @Test
    void propagatesDuplicateEmailWithoutPersistingPatient() {
        when(userCreationService.createUser(any(), any(), any()))
                .thenThrow(new UserCreationService.DuplicateEmailException());

        assertThrows(
                UserCreationService.DuplicateEmailException.class,
                () -> customerRegistrationService.registerCustomer(validRequest("199123456789")));

        verify(patientRepository, never()).saveAndFlush(any());
    }

    @Test
    void propagatesPasswordComplexityFailureWithoutPersistingPatient() {
        when(userCreationService.createUser(any(), any(), any()))
                .thenThrow(new PasswordComplexityException());

        assertThrows(
                PasswordComplexityException.class,
                () -> customerRegistrationService.registerCustomer(validRequest("199123456789")));

        verify(patientRepository, never()).saveAndFlush(any());
    }

    @Test
    void registerCustomerIsTransactional() throws Exception {
        Transactional transactional = CustomerRegistrationService.class
                .getMethod("registerCustomer", RegistrationRequest.class)
                .getAnnotation(Transactional.class);

        assertTrue(transactional != null);
    }

    @Test
    void patientSensitiveGettersAreIgnoredByJsonSerialization() throws Exception {
        assertTrue(Patient.class.getMethod("getUser").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Patient.class.getMethod("getFullNameCiphertext").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Patient.class.getMethod("getNicCiphertext").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Patient.class.getMethod("getNicHmac").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Patient.class.getMethod("getPhoneCiphertext").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Patient.class.getMethod("getAddressCiphertext").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Patient.class.getMethod("getDateOfBirthCiphertext").isAnnotationPresent(JsonIgnore.class));
        assertTrue(Patient.class.getMethod("getGenderCiphertext").isAnnotationPresent(JsonIgnore.class));
    }

    private static RegistrationRequest validRequest(String nic) {
        return new RegistrationRequest(
                "  Synthetic Patient  ",
                nic,
                "1991-05-14",
                "female",
                "0771234567",
                "synthetic.customer@example.invalid",
                "123 Synthetic Road, Colombo",
                "Synthetic-Password1");
    }
}
