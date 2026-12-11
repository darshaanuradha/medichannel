package com.medichannel.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.Locale;

public record RecordManagerPaymentRequest(
        @NotNull(message = "Payment amount is required")
        @DecimalMin(value = "0.00", message = "Payment amount must be at least 0.00")
        @Digits(integer = 10, fraction = 2,
                message = "Payment amount must have at most 10 whole digits and 2 decimal places")
        BigDecimal amount,
        @NotBlank(message = "Payment method is required")
        @Pattern(regexp = "CASH|CARD", message = "Payment method must be CASH or CARD")
        String paymentMethod,
        @Pattern(regexp = "PAID|PENDING", message = "Payment status must be PAID or PENDING")
        String paymentStatus) {

    public RecordManagerPaymentRequest(BigDecimal amount, String paymentMethod) {
        this(amount, paymentMethod, "PAID");
    }

    public RecordManagerPaymentRequest {
        if (paymentMethod != null) {
            paymentMethod = paymentMethod.trim().toUpperCase(Locale.ROOT);
        }
        if (paymentStatus == null || paymentStatus.isBlank()) {
            paymentStatus = "PAID";
        } else {
            paymentStatus = paymentStatus.trim().toUpperCase(Locale.ROOT);
        }
    }
}
