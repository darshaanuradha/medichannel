package com.medichannel.backend.service;

import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.PublicFeedbackResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Feedback;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.FeedbackRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public read-only query service for approved doctor feedback (FR-018).
 */
@Service
public class PublicFeedbackService {

    private static final int MAX_PAGE_SIZE = 50;

    private final FeedbackRepository feedbackRepository;
    private final DoctorRepository doctorRepository;
    private final SpecialisationRepository specialisationRepository;

    public PublicFeedbackService(
            FeedbackRepository feedbackRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository) {
        this.feedbackRepository = Objects.requireNonNull(feedbackRepository);
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
    }

    @Transactional(readOnly = true)
    public PageResponse<PublicFeedbackResponse> listApproved(
            Long doctorId,
            int page,
            int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters");
        }
        if (doctorId != null && doctorId <= 0) {
            throw new InvalidRequestException(
                    "Doctor ID must be positive",
                    Map.of("doctorId", "Doctor ID must be positive"));
        }

        Page<Feedback> results = feedbackRepository.findApprovedFeedback(
                doctorId != null,
                doctorId != null ? doctorId : 0L,
                PageRequest.of(page, size));
        List<Feedback> items = results.getContent();
        if (items.isEmpty()) {
            return PageResponse.from(results.map(ignored -> null));
        }

        Set<Long> doctorIds = items.stream()
                .map(Feedback::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Doctor> doctorsById = doctorIds.isEmpty()
                ? Map.of()
                : doctorRepository.findAllById(doctorIds).stream()
                        .collect(Collectors.toMap(Doctor::getId, Function.identity()));

        Set<Long> specIds = doctorsById.values().stream()
                .map(Doctor::getSpecialisationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> specNamesById = specIds.isEmpty()
                ? Map.of()
                : specialisationRepository.findAllById(specIds).stream()
                        .collect(Collectors.toMap(Specialisation::getId, Specialisation::getName));

        return PageResponse.from(results.map(feedback -> {
            Doctor doctor = doctorsById.get(feedback.getDoctorId());
            String doctorName = doctor != null ? doctor.getDisplayName() : "";
            String specName = doctor != null && doctor.getSpecialisationId() != null
                    ? specNamesById.getOrDefault(doctor.getSpecialisationId(), "")
                    : "";

            return new PublicFeedbackResponse(
                    feedback.getId(),
                    feedback.getDoctorId(),
                    doctorName,
                    specName,
                    feedback.getRating(),
                    feedback.getComment(),
                    feedback.getCreatedAt());
        }));
    }
}
