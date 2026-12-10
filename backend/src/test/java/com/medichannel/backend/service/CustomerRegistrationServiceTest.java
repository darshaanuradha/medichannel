package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.RegistrationRequest;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.PatientRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CustomerRegistrationServiceTest {

    @Mock
    private UserCreationService userCreationService;

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private PersonalDataEncryptionService personalDataEncryptionService;

    @Mock
    private NicHmacService nicHmacService;

    private CustomerRegistrationService service;

    @BeforeEach
    void setUp() {
        service = new CustomerRegistrationService(
                userCreationService,
                patientRepository,
                personalDataEncryptionService,
                nicHmacService);
    }

    @Test
    void registrationCreatesCustomerUserAndEncryptedPatientProfile() {
        User mockUser = org.mockito.Mockito.mock(User.class);
        when(mockUser.getId()).thenReturn(88L);

        when(nicHmacService.computeNicHmac("912345678V")).thenReturn("nic-hmac");
        when(patientRepository.findByNicHmac("nic-hmac")).thenReturn(Optional.empty());
        when(userCreationService.createUser("patient@example.invalid", "StrongPass!1", "CUSTOMER"))
                .thenReturn(mockUser);
        when(personalDataEncryptionService.encrypt(any()))
                .thenAnswer(inv -> "enc:" + inv.getArgument(0, String.class));
        when(patientRepository.saveAndFlush(any(Patient.class)))
                .thenAnswer(inv -> inv.getArgument(0, Patient.class));

        RegistrationRequest request = new RegistrationRequest(
                "Synthetic Patient",
                "912345678v",
                "1991-05-14",
                "female",
                "0771234567",
                "patient@example.invalid",
                "12 Sample Road, Colombo",
                "StrongPass!1");

        Patient saved = service.registerCustomer(request);

        ArgumentCaptor<Patient> captor = ArgumentCaptor.forClass(Patient.class);
        verify(patientRepository).saveAndFlush(captor.capture());
        assertEquals(88L, captor.getValue().getUserId());
        assertEquals("enc:Synthetic Patient", captor.getValue().getFullNameCiphertext());
        assertEquals("enc:912345678V", captor.getValue().getNicCiphertext());
        assertEquals("nic-hmac", captor.getValue().getNicHmac());
        assertEquals("enc:1991-05-14", captor.getValue().getDateOfBirthCiphertext());
        assertEquals("enc:FEMALE", captor.getValue().getGenderCiphertext());
        assertEquals("enc:0771234567", captor.getValue().getPhoneCiphertext());
        assertEquals("enc:12 Sample Road, Colombo", captor.getValue().getAddressCiphertext());
        assertEquals(88L, saved.getUserId());
    }

    @Test
    void duplicateNicThrowsDuplicateNicExceptionBeforeCreatingUser() {
        when(nicHmacService.computeNicHmac("912345678V")).thenReturn("nic-hmac");
        when(patientRepository.findByNicHmac("nic-hmac")).thenReturn(Optional.of(new Patient()));

        RegistrationRequest request = new RegistrationRequest(
                "Synthetic Patient",
                "912345678V",
                "1991-05-14",
                "FEMALE",
                "0771234567",
                "patient@example.invalid",
                "12 Sample Road, Colombo",
                "StrongPass!1");

        assertThrows(
                CustomerRegistrationService.DuplicateNicException.class,
                () -> service.registerCustomer(request));
    }
}
