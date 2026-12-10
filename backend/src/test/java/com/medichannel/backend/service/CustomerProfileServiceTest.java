package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CustomerProfileResponse;
import com.medichannel.backend.dto.CustomerProfileUpdateRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class CustomerProfileServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private EmailEncryptionService emailEncryptionService;

    @Mock
    private EmailHmacService emailHmacService;

    @Mock
    private PersonalDataEncryptionService personalDataEncryptionService;

    @Mock
    private NicHmacService nicHmacService;

    private CustomerProfileService service;

    @BeforeEach
    void setUp() {
        service = new CustomerProfileService(
                userRepository,
                patientRepository,
                emailEncryptionService,
                emailHmacService,
                personalDataEncryptionService,
                nicHmacService);
    }

    @Test
    void getProfileDecryptsCustomerDetails() {
        User user = activeCustomerUser(42L);
        user.setEmailCiphertext("enc-email");
        Patient patient = new Patient();
        patient.setUserId(42L);
        patient.setFullNameCiphertext("enc:Jane Doe");
        patient.setNicCiphertext("enc:912345678V");
        patient.setDateOfBirthCiphertext("enc:1991-05-14");
        patient.setGenderCiphertext("enc:FEMALE");
        patient.setPhoneCiphertext("enc:0771234567");
        patient.setAddressCiphertext("enc:Colombo 07");

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(emailEncryptionService.decrypt("enc-email")).thenReturn("jane@example.invalid");
        when(personalDataEncryptionService.decrypt(any()))
                .thenAnswer(inv -> inv.getArgument(0, String.class).replace("enc:", ""));

        CustomerProfileResponse response = service.getProfile(42L);

        assertEquals("Jane Doe", response.fullName());
        assertEquals("912345678V", response.nic());
        assertEquals("jane@example.invalid", response.email());
    }

    @Test
    void nonCustomerUserIsRejectedFromProfileAccess() {
        User doctor = Mockito.mock(User.class);
        when(doctor.getAccountStatus()).thenReturn(AccountStatus.ACTIVE);
        when(doctor.isLocked()).thenReturn(false);
        when(doctor.getRole()).thenReturn("DOCTOR");
        when(userRepository.findById(42L)).thenReturn(Optional.of(doctor));

        assertThrows(AccessDeniedException.class, () -> service.getProfile(42L));
    }

    @Test
    void updateProfileEncryptsUpdatedFieldsAndComputesHmacs() {
        User user = activeCustomerUser(42L);
        Patient patient = new Patient();
        patient.setId(51L);
        patient.setUserId(42L);

        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUserId(42L)).thenReturn(Optional.of(patient));
        when(emailHmacService.computeEmailHmac("updated@example.invalid")).thenReturn("email-hmac");
        when(userRepository.findByEmailHmac("email-hmac")).thenReturn(Optional.empty());
        when(nicHmacService.computeNicHmac("199112345678")).thenReturn("nic-hmac");
        when(patientRepository.findByNicHmac("nic-hmac")).thenReturn(Optional.empty());
        when(emailEncryptionService.encrypt("updated@example.invalid")).thenReturn("enc-updated-email");
        when(personalDataEncryptionService.encrypt(any()))
                .thenAnswer(inv -> "enc:" + inv.getArgument(0, String.class));

        CustomerProfileUpdateRequest update = new CustomerProfileUpdateRequest(
                "Updated Patient",
                "199112345678",
                "1991-05-14",
                "OTHER",
                "0719876543",
                "updated@example.invalid",
                "45 Kandy Road, Colombo");

        CustomerProfileResponse response = service.updateProfile(42L, update);

        assertEquals("Updated Patient", response.fullName());
        assertEquals("199112345678", response.nic());
        assertEquals("enc-updated-email", user.getEmailCiphertext());
        assertEquals("nic-hmac", patient.getNicHmac());
    }

    private static User activeCustomerUser(Long id) {
        User user = new User();
        user.setRole("CUSTOMER");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setLocked(false);
        return user;
    }
}
