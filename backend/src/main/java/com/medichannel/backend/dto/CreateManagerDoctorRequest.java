package com.medichannel.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateManagerDoctorRequest(
        @NotNull(message = "Doctor user account is required")
        @Positive(message = "Doctor user account must be positive")
        Long userId,
        @NotNull(message = "Specialisation is required")
        @Positive(message = "Specialisation must be positive")
        Long specialisationId,
        @NotBlank(message = "Display name is required")
        @Size(max = 200, message = "Display name must not exceed 200 characters")
        String displayName,
        @NotBlank(message = "SLMC number is required")
        @Size(max = 80, message = "SLMC number must not exceed 80 characters")
        String slmcNumber,
        @Size(max = 2000, message = "Qualifications must not exceed 2000 characters")
        String qualifications,
        @NotNull(message = "Consultation fee is required")
        @DecimalMin(value = "0.00", message = "Consultation fee must be at least 0.00")
        @Digits(integer = 10, fraction = 2,
                message = "Consultation fee must have at most 10 whole digits and 2 decimal places")
        BigDecimal consultationFee,
        @Size(max = 4000, message = "Bio must not exceed 4000 characters")
        String bio,
        Boolean active) {

    public CreateManagerDoctorRequest {
        if (displayName != null) {
            displayName = displayName.trim();
        }
        if (slmcNumber != null) {
            slmcNumber = slmcNumber.trim();
        }
        if (qualifications != null) {
            String trimmed = qualifications.trim();
            qualifications = trimmed.isEmpty() ? null : trimmed;
        }
        if (bio != null) {
            String trimmed = bio.trim();
            bio = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
