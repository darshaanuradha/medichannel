package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.config.EmailEncryptionProperties;
import com.medichannel.backend.config.EmailHmacProperties;
import com.medichannel.backend.dto.CustomerProfileResponse;
import com.medichannel.backend.dto.CustomerProfileUpdateRequest;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

class CustomerProfileServiceTest {

    private static final String ENCRYPTION_KEY =
            Base64.getEncoder().encodeToString(new byte[32]);
    private static final String HMAC_KEY =
            "synthetic-customer-profile-hmac-key-material-32b";

    private UserRepository userRepository;
    private PatientRepository patientRepository;
    private EmailEncryptionService emailEncryptionService;
    private EmailHmacService emailHmacService;
    private PersonalDataEncryptionService personalDataEncryptionService;
    private NicHmacService nicHmacService;
    private CustomerProfileService customerProfileService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        patientRepository = mock(PatientRepository.class);
        emailEncryptionService = new EmailEncryptionService(
                new EmailEncryptionProperties(ENCRYPTION_KEY));
        emailHmacService = new EmailHmacService(new EmailHmacProperties(HMAC_KEY));
        personalDataEncryptionService = new PersonalDataEncryptionService(emailEncryptionService);
        nicHmacService = new NicHmacService(new EmailHmacProperties(HMAC_KEY));
        customerProfileService = new CustomerProfileService(
                userRepository,
                patientRepository,
                emailEncryptionService,
                emailHmacService,
                personalDataEncryptionService,
                nicHmacService);

        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(patientRepository.saveAndFlush(any(Patient.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void returnsDecryptedProfileForAuthenticatedActiveCustomer() throws Exception {
        User user = createCustomerUser(42L, "synthetic.customer@example.invalid");
        Patient patient = createPatient(100L, user, "912345678V");
        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));

        CustomerProfileResponse response = customerProfileService.getProfile(42L);

        assertEquals("Synthetic Patient", response.fullName());
        assertEquals("912345678V", response.nic());
        assertEquals("1991-05-14", response.dateOfBirth());
        assertEquals("FEMALE", response.gender());
        assertEquals("0771234567", response.phone());
        assertEquals("synthetic.customer@example.invalid", response.email());
        assertEquals("123 Synthetic Road, Colombo", response.address());
    }

    @Test
    void throwsNotFoundWhenPatientRecordIsMissing() throws Exception {
        User user = createCustomerUser(42L, "synthetic.customer@example.invalid");
        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.empty());

        assertThrows(
                CustomerProfileService.ProfileNotFoundException.class,
                () -> customerProfileService.getProfile(42L));
    }

    @Test
    void deniesInactiveOrNonCustomerAccountOnReadAndUpdate() throws Exception {
        User inactiveUser = createCustomerUser(42L, "inactive@example.invalid");
        inactiveUser.setActive(false);
        when(userRepository.findById(42L)).thenReturn(Optional.of(inactiveUser));

        assertThrows(AccessDeniedException.class, () -> customerProfileService.getProfile(42L));
        assertThrows(
                AccessDeniedException.class,
                () -> customerProfileService.updateProfile(42L, validUpdateRequest()));

        User managerUser = createCustomerUser(43L, "manager@example.invalid");
        managerUser.setRole("MANAGER");
        when(userRepository.findById(43L)).thenReturn(Optional.of(managerUser));

        assertThrows(AccessDeniedException.class, () -> customerProfileService.getProfile(43L));
    }

    @Test
    void updatesOwnProfileWithFreshRandomNoncesAndUpdatedHmacs() throws Exception {
        User user = createCustomerUser(42L, "old.customer@example.invalid");
        Patient patient = createPatient(100L, user, "912345678V");
        String oldEmailCiphertext = user.getEmailCiphertext();
        String oldFullNameCiphertext = patient.getFullNameCiphertext();
        String oldNicCiphertext = patient.getNicCiphertext();

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(userRepository.findByEmailHmac(any())).thenReturn(Optional.empty());
        when(patientRepository.findByNicHmac(any())).thenReturn(Optional.empty());

        CustomerProfileResponse updated = customerProfileService.updateProfile(42L, validUpdateRequest());

        assertEquals("Updated Synthetic Patient", updated.fullName());
        assertEquals("199123456789", updated.nic());
        assertEquals("1992-08-20", updated.dateOfBirth());
        assertEquals("MALE", updated.gender());
        assertEquals("0719876543", updated.phone());
        assertEquals("updated.customer@example.invalid", updated.email());
        assertEquals("456 New Synthetic Avenue, Kandy", updated.address());

        assertNotEquals(oldEmailCiphertext, user.getEmailCiphertext());
        assertNotEquals(oldFullNameCiphertext, patient.getFullNameCiphertext());
        assertNotEquals(oldNicCiphertext, patient.getNicCiphertext());

        assertEquals(
                "updated.customer@example.invalid",
                emailEncryptionService.decrypt(user.getEmailCiphertext()));
        assertEquals(
                emailHmacService.computeEmailHmac("updated.customer@example.invalid"),
                user.getEmailHmac());
        assertEquals(
                "199123456789",
                personalDataEncryptionService.decrypt(patient.getNicCiphertext()));
        assertEquals(
                nicHmacService.computeNicHmac("199123456789"),
                patient.getNicHmac());

        verify(userRepository).saveAndFlush(user);
        verify(patientRepository).saveAndFlush(patient);
    }

    @Test
    void allowsKeepingOwnEmailAndNicWithFreshNoncesOnUpdate() throws Exception {
        User user = createCustomerUser(42L, "updated.customer@example.invalid");
        Patient patient = createPatient(100L, user, "199123456789");
        String originalEmailCiphertext = user.getEmailCiphertext();
        String originalNicCiphertext = patient.getNicCiphertext();

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(userRepository.findByEmailHmac(user.getEmailHmac())).thenReturn(Optional.of(user));
        when(patientRepository.findByNicHmac(patient.getNicHmac())).thenReturn(Optional.of(patient));

        CustomerProfileResponse updated = customerProfileService.updateProfile(42L, validUpdateRequest());

        assertEquals("updated.customer@example.invalid", updated.email());
        assertEquals("199123456789", updated.nic());
        assertNotEquals(originalEmailCiphertext, user.getEmailCiphertext());
        assertNotEquals(originalNicCiphertext, patient.getNicCiphertext());
    }

    @Test
    void rejectsEmailOwnedByAnotherUser() throws Exception {
        User user = createCustomerUser(42L, "own.customer@example.invalid");
        Patient patient = createPatient(100L, user, "912345678V");
        User otherUser = createCustomerUser(99L, "updated.customer@example.invalid");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(userRepository.findByEmailHmac(otherUser.getEmailHmac()))
                .thenReturn(Optional.of(otherUser));

        assertThrows(
                CustomerProfileService.ProfileConflictException.class,
                () -> customerProfileService.updateProfile(42L, validUpdateRequest()));

        verify(userRepository, never()).saveAndFlush(any());
        verify(patientRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsNicOwnedByAnotherPatient() throws Exception {
        User user = createCustomerUser(42L, "own.customer@example.invalid");
        Patient patient = createPatient(100L, user, "912345678V");
        User otherUser = createCustomerUser(99L, "other@example.invalid");
        Patient otherPatient = createPatient(101L, otherUser, "199123456789");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(userRepository.findByEmailHmac(any())).thenReturn(Optional.empty());
        when(patientRepository.findByNicHmac(otherPatient.getNicHmac()))
                .thenReturn(Optional.of(otherPatient));

        assertThrows(
                CustomerProfileService.ProfileConflictException.class,
                () -> customerProfileService.updateProfile(42L, validUpdateRequest()));

        verify(userRepository, never()).saveAndFlush(any());
        verify(patientRepository, never()).saveAndFlush(any());
    }

    @Test
    void translatesConcurrentUniqueViolationToProfileConflictException() throws Exception {
        User user = createCustomerUser(42L, "own.customer@example.invalid");
        Patient patient = createPatient(100L, user, "912345678V");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(userRepository.findByEmailHmac(any())).thenReturn(Optional.empty());
        when(patientRepository.findByNicHmac(any())).thenReturn(Optional.empty());
        when(patientRepository.saveAndFlush(any(Patient.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "sensitive db conflict",
                        new SQLException("sensitive db conflict", "23505")));

        CustomerProfileService.ProfileConflictException exception = assertThrows(
                CustomerProfileService.ProfileConflictException.class,
                () -> customerProfileService.updateProfile(42L, validUpdateRequest()));

        assertEquals("Profile could not be updated", exception.getMessage());
    }

    @Test
    void serviceMethodsAreTransactional() throws Exception {
        Transactional getTx = CustomerProfileService.class
                .getMethod("getProfile", Long.class)
                .getAnnotation(Transactional.class);
        Transactional updateTx = CustomerProfileService.class
                .getMethod("updateProfile", Long.class, CustomerProfileUpdateRequest.class)
                .getAnnotation(Transactional.class);

        assertTrue(getTx != null && getTx.readOnly());
        assertTrue(updateTx != null && !updateTx.readOnly());
    }

    private User createCustomerUser(Long id, String email) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole("CUSTOMER");
        user.setActive(true);
        user.setEmailCiphertext(emailEncryptionService.encrypt(email));
        user.setEmailHmac(emailHmacService.computeEmailHmac(email));
        user.setPasswordHash("$2a$04$synthetic-hash");
        return user;
    }

    private Patient createPatient(Long id, User user, String nic) throws Exception {
        Patient patient = new Patient();
        setId(patient, id);
        patient.setUser(user);
        patient.setFullNameCiphertext(personalDataEncryptionService.encrypt("Synthetic Patient"));
        patient.setNicCiphertext(personalDataEncryptionService.encrypt(nic));
        patient.setNicHmac(nicHmacService.computeNicHmac(nic));
        patient.setDateOfBirthCiphertext(personalDataEncryptionService.encrypt("1991-05-14"));
        patient.setGenderCiphertext(personalDataEncryptionService.encrypt("FEMALE"));
        patient.setPhoneCiphertext(personalDataEncryptionService.encrypt("0771234567"));
        patient.setAddressCiphertext(
                personalDataEncryptionService.encrypt("123 Synthetic Road, Colombo"));
        return patient;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }

    private static CustomerProfileUpdateRequest validUpdateRequest() {
        return new CustomerProfileUpdateRequest(
                "Updated Synthetic Patient",
                "199123456789",
                "1992-08-20",
                "male",
                "0719876543",
                "  UPDATED.Customer@Example.Invalid ",
                "456 New Synthetic Avenue, Kandy");
    }
}
