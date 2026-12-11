package com.medichannel.backend.service;

import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.UserRepository;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CurrentUserDisplayNameService {

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final PersonalDataEncryptionService personalDataEncryptionService;
    private final StaffDisplayNameEncryptionService staffDisplayNameEncryptionService;

    public CurrentUserDisplayNameService(
            UserRepository userRepository,
            PatientRepository patientRepository,
            DoctorRepository doctorRepository,
            ObjectProvider<PersonalDataEncryptionService> personalDataEncryptionProvider,
            ObjectProvider<StaffDisplayNameEncryptionService> staffDisplayNameEncryptionProvider) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.patientRepository = Objects.requireNonNull(patientRepository);
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.personalDataEncryptionService = personalDataEncryptionProvider != null
                ? personalDataEncryptionProvider.getIfAvailable()
                : null;
        this.staffDisplayNameEncryptionService = staffDisplayNameEncryptionProvider != null
                ? staffDisplayNameEncryptionProvider.getIfAvailable()
                : null;
    }

    @Transactional(readOnly = true)
    public String resolveDisplayName(Long userId, String role) {
        if (userId == null || role == null) {
            return null;
        }

        if ("CUSTOMER".equals(role)) {
            String patientName = resolvePatientFullName(userId);
            if (patientName != null) {
                return patientName;
            }
            return resolveUserStaffDisplayName(userId);
        }

        if ("DOCTOR".equals(role)) {
            String doctorName = doctorRepository.findByUserId(userId)
                    .map(Doctor::getDisplayName)
                    .map(CurrentUserDisplayNameService::blankToNull)
                    .orElse(null);
            if (doctorName != null) {
                return doctorName;
            }
            return resolveUserStaffDisplayName(userId);
        }

        return resolveUserStaffDisplayName(userId);
    }

    private String resolvePatientFullName(Long userId) {
        if (personalDataEncryptionService == null) {
            return null;
        }
        String ciphertext = patientRepository.findByUserId(userId)
                .map(Patient::getFullNameCiphertext)
                .filter(value -> !value.isBlank())
                .orElse(null);
        if (ciphertext == null) {
            return null;
        }
        try {
            return blankToNull(personalDataEncryptionService.decrypt(ciphertext));
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private String resolveUserStaffDisplayName(Long userId) {
        if (staffDisplayNameEncryptionService == null) {
            return null;
        }
        String ciphertext = userRepository.findById(userId)
                .map(User::getDisplayNameCiphertext)
                .filter(value -> !value.isBlank())
                .orElse(null);
        if (ciphertext == null) {
            return null;
        }
        try {
            return blankToNull(staffDisplayNameEncryptionService.decrypt(userId, ciphertext));
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
