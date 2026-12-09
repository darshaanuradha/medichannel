package com.medichannel.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;

public record CreateManagerSessionRequest(
        @NotNull(message = "Doctor is required")
        @Positive(message = "Doctor ID must be positive")
        Long doctorId,
        @Positive(message = "Room ID must be positive")
        Long roomId,
        @NotNull(message = "Session date is required")
        LocalDate sessionDate,
        @NotNull(message = "Start time is required")
        LocalTime startTime,
        @NotNull(message = "End time is required")
        LocalTime endTime,
        @NotBlank(message = "Session type is required")
        @Pattern(regexp = "PHYSICAL|ONLINE", message = "Session type must be PHYSICAL or ONLINE")
        String sessionType,
        @NotNull(message = "Minutes per patient is required")
        @Min(value = 5, message = "Minutes per patient must be at least 5")
        @Max(value = 30, message = "Minutes per patient must not exceed 30")
        Integer minutesPerPatient,
        @NotNull(message = "Maximum patients is required")
        @Min(value = 1, message = "Maximum patients must be at least 1")
        @Max(value = 60, message = "Maximum patients must not exceed 60")
        Integer maxPatients,
        @NotNull(message = "Session fee is required")
        @DecimalMin(value = "0.00", message = "Session fee must be at least 0.00")
        @Digits(integer = 10, fraction = 2,
                message = "Session fee must have at most 10 whole digits and 2 decimal places")
        BigDecimal fee) {

    public CreateManagerSessionRequest {
        if (sessionType != null) {
            sessionType = sessionType.trim().toUpperCase(Locale.ROOT);
        }
    }
}
