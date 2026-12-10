package com.medichannel.backend.service;

import com.medichannel.backend.config.CacheConfig;
import com.medichannel.backend.dto.ManagerSpecialisationRequest;
import com.medichannel.backend.dto.ManagerSpecialisationResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.util.Map;
import java.util.Objects;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages clinic specialisations for MN-01 without deleting historical records (BR-11).
 */
@Service
public class ManagerSpecialisationService {

    private static final String SPECIALISATION_NAME_CONSTRAINT = "specialisations_name_key";
    private static final String DUPLICATE_NAME_MESSAGE = "Specialisation name already exists";
    private static final String DUPLICATE_NAME_FIELD_MESSAGE =
            "A specialisation with this name already exists";

    private final SpecialisationRepository specialisationRepository;

    public ManagerSpecialisationService(SpecialisationRepository specialisationRepository) {
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerSpecialisationResponse> list(
            int page,
            int size,
            Boolean active,
            String search) {
        boolean hasSearch = ManagerQuerySupport.hasSearchText(search);
        String searchPattern = ManagerQuerySupport.toLikePattern(search);

        Page<Specialisation> results = specialisationRepository.findFiltered(
                active != null,
                Boolean.TRUE.equals(active),
                hasSearch,
                searchPattern,
                PageRequest.of(page, size));
        return PageResponse.from(results.map(ManagerSpecialisationService::toResponse));
    }

    @CacheEvict(
            cacheNames = {CacheConfig.CACHE_PUBLIC_SPECIALISATIONS, CacheConfig.CACHE_PUBLIC_DOCTORS},
            allEntries = true)
    @Transactional
    public ManagerSpecialisationResponse create(ManagerSpecialisationRequest request) {
        Objects.requireNonNull(request, "Specialisation request must not be null");
        String name = request.name();
        if (specialisationRepository.existsByNameIgnoreCase(name)) {
            throw duplicateNameConflict();
        }

        Specialisation specialisation = new Specialisation();
        specialisation.setName(name);
        specialisation.setDescription(request.description());
        specialisation.setActive(request.active() == null || request.active());

        return saveAndMap(specialisation);
    }

    @CacheEvict(
            cacheNames = {CacheConfig.CACHE_PUBLIC_SPECIALISATIONS, CacheConfig.CACHE_PUBLIC_DOCTORS},
            allEntries = true)
    @Transactional
    public ManagerSpecialisationResponse update(Long id, ManagerSpecialisationRequest request) {
        Objects.requireNonNull(request, "Specialisation request must not be null");
        Specialisation specialisation = findByIdOrThrow(id);
        String name = request.name();
        if (specialisationRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw duplicateNameConflict();
        }

        specialisation.setName(name);
        specialisation.setDescription(request.description());
        if (request.active() != null) {
            specialisation.setActive(request.active());
        }

        return saveAndMap(specialisation);
    }

    @CacheEvict(
            cacheNames = {CacheConfig.CACHE_PUBLIC_SPECIALISATIONS, CacheConfig.CACHE_PUBLIC_DOCTORS},
            allEntries = true)
    @Transactional
    public ManagerSpecialisationResponse updateStatus(Long id, boolean active) {
        Specialisation specialisation = findByIdOrThrow(id);
        specialisation.setActive(active);
        return toResponse(specialisationRepository.saveAndFlush(specialisation));
    }

    private Specialisation findByIdOrThrow(Long id) {
        return specialisationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Specialisation was not found"));
    }

    private ManagerSpecialisationResponse saveAndMap(Specialisation specialisation) {
        try {
            return toResponse(specialisationRepository.saveAndFlush(specialisation));
        } catch (DataIntegrityViolationException exception) {
            if (UniqueConstraintViolationClassifier.hasUniqueConstraintViolation(
                    exception, SPECIALISATION_NAME_CONSTRAINT)
                    || UniqueConstraintViolationClassifier.isUniqueViolation(exception)) {
                throw duplicateNameConflict();
            }
            throw exception;
        }
    }

    private static ResourceConflictException duplicateNameConflict() {
        return new ResourceConflictException(
                DUPLICATE_NAME_MESSAGE,
                Map.of("name", DUPLICATE_NAME_FIELD_MESSAGE));
    }

    private static ManagerSpecialisationResponse toResponse(Specialisation specialisation) {
        return new ManagerSpecialisationResponse(
                specialisation.getId(),
                specialisation.getName(),
                specialisation.getDescription(),
                specialisation.isActive());
    }
}
