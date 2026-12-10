package com.medichannel.backend.service;

import com.medichannel.backend.dto.CreateManagerDoctorRequest;
import com.medichannel.backend.dto.EligibleDoctorUserResponse;
import com.medichannel.backend.dto.ManagerDoctorResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.UpdateManagerDoctorRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.medichannel.backend.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages doctor profiles and eligible DOCTOR user lookup for MN-01 (BR-11 non-deletion).
 */
@Service
public class ManagerDoctorService {

    private static final String DOCTOR_ROLE = "DOCTOR";
    private static final List<AccountStatus> ELIGIBLE_STATUSES =
            List.of(AccountStatus.ACTIVE, AccountStatus.PENDING_ACTIVATION);
    private static final String DOCTOR_USER_ID_CONSTRAINT = "doctors_user_id_key";
    private static final String DOCTOR_SLMC_CONSTRAINT = "doctors_slmc_number_key";

    private final DoctorRepository doctorRepository;
    private final UserRepository userRepository;
    private final SpecialisationRepository specialisationRepository;
    private final StaffDisplayNameEncryptionService displayNameEncryptionService;

    public ManagerDoctorService(
            DoctorRepository doctorRepository,
            UserRepository userRepository,
            SpecialisationRepository specialisationRepository,
            StaffDisplayNameEncryptionService displayNameEncryptionService) {
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.displayNameEncryptionService = Objects.requireNonNull(displayNameEncryptionService);
    }

    @Transactional(readOnly = true)
    public List<EligibleDoctorUserResponse> listEligibleUsers() {
        return userRepository.findEligibleDoctorUsers(ELIGIBLE_STATUSES)
                .stream()
                .map(this::toEligibleUserResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerDoctorResponse> list(
            int page,
            int size,
            Boolean active,
            Long specialisationId,
            String search) {
        boolean hasSearch = ManagerQuerySupport.hasSearchText(search);
        String searchPattern = ManagerQuerySupport.toLikePattern(search);

        Page<Doctor> results = doctorRepository.findFiltered(
                active != null,
                Boolean.TRUE.equals(active),
                specialisationId != null,
                specialisationId != null ? specialisationId : 0L,
                hasSearch,
                searchPattern,
                PageRequest.of(page, size));

        Set<Long> specIds = results.getContent().stream()
                .map(Doctor::getSpecialisationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> specNamesById = specIds.isEmpty()
                ? Map.of()
                : specialisationRepository.findAllById(specIds).stream()
                        .collect(Collectors.toMap(Specialisation::getId, Specialisation::getName));

        return PageResponse.from(results.map(doctor -> toResponse(
                doctor,
                specNamesById.getOrDefault(doctor.getSpecialisationId(), ""))));
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerDoctorResponse create(CreateManagerDoctorRequest request) {
        Objects.requireNonNull(request, "Doctor request must not be null");

        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor user account was not found"));
        if (!DOCTOR_ROLE.equals(user.getRole())) {
            throw new InvalidRequestException(
                    "Selected user account does not have the DOCTOR role",
                    Map.of("userId", "Selected user account must have the DOCTOR role"));
        }
        if (doctorRepository.existsByUserId(user.getId())) {
            throw duplicateUserConflict();
        }

        Specialisation specialisation = specialisationRepository.findById(request.specialisationId())
                .orElseThrow(() -> new ResourceNotFoundException("Specialisation was not found"));
        if (!specialisation.isActive()) {
            throw inactiveSpecialisationError();
        }

        if (doctorRepository.existsBySlmcNumberIgnoreCase(request.slmcNumber())) {
            throw duplicateSlmcConflict();
        }
        BigDecimal normalizedFee = normalizeFee(request.consultationFee());

        Doctor doctor = new Doctor();
        doctor.setUserId(user.getId());
        doctor.setSpecialisationId(specialisation.getId());
        doctor.setDisplayName(request.displayName());
        doctor.setSlmcNumber(request.slmcNumber());
        doctor.setQualifications(request.qualifications());
        doctor.setConsultationFee(normalizedFee);
        doctor.setBio(request.bio());
        doctor.setActive(request.active() == null || request.active());

        return saveAndMap(doctor, specialisation.getName());
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerDoctorResponse update(Long id, UpdateManagerDoctorRequest request) {
        Objects.requireNonNull(request, "Doctor request must not be null");

        Doctor doctor = findByIdOrThrow(id);
        Specialisation specialisation = specialisationRepository.findById(request.specialisationId())
                .orElseThrow(() -> new ResourceNotFoundException("Specialisation was not found"));
        boolean changingSpecialisation =
                !Objects.equals(doctor.getSpecialisationId(), specialisation.getId());
        if (changingSpecialisation && !specialisation.isActive()) {
            throw inactiveSpecialisationError();
        }

        if (doctorRepository.existsBySlmcNumberIgnoreCaseAndIdNot(request.slmcNumber(), id)) {
            throw duplicateSlmcConflict();
        }
        BigDecimal normalizedFee = normalizeFee(request.consultationFee());

        doctor.setSpecialisationId(specialisation.getId());
        doctor.setDisplayName(request.displayName());
        doctor.setSlmcNumber(request.slmcNumber());
        doctor.setQualifications(request.qualifications());
        doctor.setConsultationFee(normalizedFee);
        doctor.setBio(request.bio());
        if (request.active() != null) {
            doctor.setActive(request.active());
        }

        return saveAndMap(doctor, specialisation.getName());
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerDoctorResponse updateStatus(Long id, boolean active) {
        Doctor doctor = findByIdOrThrow(id);
        doctor.setActive(active);
        Doctor saved = doctorRepository.saveAndFlush(doctor);
        String specName = specialisationRepository.findById(saved.getSpecialisationId())
                .map(Specialisation::getName)
                .orElse("");
        return toResponse(saved, specName);
    }

    private EligibleDoctorUserResponse toEligibleUserResponse(User user) {
        String decryptedDisplayName = null;
        String encrypted = user.getDisplayNameCiphertext();
        if (encrypted != null && !encrypted.isBlank() && user.getId() != null) {
            decryptedDisplayName = displayNameEncryptionService.decrypt(user.getId(), encrypted);
        }
        String accountStatus = user.getAccountStatus() != null
                ? user.getAccountStatus().name()
                : AccountStatus.ACTIVE.name();
        return new EligibleDoctorUserResponse(user.getId(), accountStatus, decryptedDisplayName);
    }

    private Doctor findByIdOrThrow(Long id) {
        return doctorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile was not found"));
    }

    private ManagerDoctorResponse saveAndMap(Doctor doctor, String specialisationName) {
        try {
            return toResponse(doctorRepository.saveAndFlush(doctor), specialisationName);
        } catch (DataIntegrityViolationException exception) {
            if (UniqueConstraintViolationClassifier.hasUniqueConstraintViolation(
                    exception, DOCTOR_USER_ID_CONSTRAINT)) {
                throw duplicateUserConflict();
            }
            if (UniqueConstraintViolationClassifier.hasUniqueConstraintViolation(
                    exception, DOCTOR_SLMC_CONSTRAINT)) {
                throw duplicateSlmcConflict();
            }
            if (UniqueConstraintViolationClassifier.isUniqueViolation(exception)) {
                throw new ResourceConflictException(
                        "Doctor profile conflicts with an existing record");
            }
            throw exception;
        }
    }

    private static BigDecimal normalizeFee(BigDecimal fee) {
        if (fee == null || fee.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidRequestException(
                    "Consultation fee must be at least 0.00",
                    Map.of("consultationFee", "Consultation fee must be at least 0.00"));
        }
        return fee.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static ResourceConflictException duplicateUserConflict() {
        return new ResourceConflictException(
                "Doctor user account is already linked to a profile",
                Map.of("userId", "This doctor account already has a profile"));
    }

    private static ResourceConflictException duplicateSlmcConflict() {
        return new ResourceConflictException(
                "SLMC registration number already exists",
                Map.of("slmcNumber", "A doctor with this SLMC number already exists"));
    }

    private static InvalidRequestException inactiveSpecialisationError() {
        return new InvalidRequestException(
                "Selected specialisation is inactive",
                Map.of("specialisationId", "Selected specialisation must be active"));
    }

    private static ManagerDoctorResponse toResponse(Doctor doctor, String specialisationName) {
        return new ManagerDoctorResponse(
                doctor.getId(),
                doctor.getUserId(),
                doctor.getSpecialisationId(),
                specialisationName,
                doctor.getDisplayName(),
                doctor.getSlmcNumber(),
                doctor.getQualifications(),
                doctor.getConsultationFee(),
                doctor.getBio(),
                doctor.isActive());
    }
}
