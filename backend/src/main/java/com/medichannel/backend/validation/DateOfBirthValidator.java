package com.medichannel.backend.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

public class DateOfBirthValidator implements ConstraintValidator<ValidDateOfBirth, String> {

    private static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    private static final LocalDate EARLIEST_ALLOWED_DATE = LocalDate.of(1900, 1, 1);
    private static final DateTimeFormatter STRICT_ISO_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }

        String trimmed = value.trim();
        LocalDate parsedDate;
        try {
            parsedDate = LocalDate.parse(trimmed, STRICT_ISO_DATE);
        } catch (DateTimeParseException exception) {
            return false;
        }

        LocalDate todayInColombo = LocalDate.now(COLOMBO_ZONE);
        return !parsedDate.isBefore(EARLIEST_ALLOWED_DATE)
                && parsedDate.isBefore(todayInColombo);
    }
}
