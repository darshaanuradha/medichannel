package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.medichannel.backend.validation.ValidDateOfBirth;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RegistrationRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
        String fullName,
        @NotBlank(message = "NIC is required")
        @Pattern(
                regexp = "^([0-9]{9}[VvXx]|[0-9]{12})$",
                message = "NIC must be 9 digits followed by V or X, or 12 digits")
        String nic,
        @NotBlank(message = "Date of birth is required")
        @ValidDateOfBirth
        String dateOfBirth,
        @NotBlank(message = "Gender is required")
        @Pattern(
                regexp = "^(MALE|FEMALE|OTHER)$",
                message = "Gender must be MALE, FEMALE, or OTHER")
        String gender,
        @NotBlank(message = "Phone number is required")
        @Pattern(
                regexp = "^07[0-9]{8}$",
                message = "Phone number must be in the format 07XXXXXXXX")
        String phone,
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 254, message = "Email must be at most 254 characters")
        String email,
        @NotBlank(message = "Address is required")
        @Size(min = 5, max = 500, message = "Address must be between 5 and 500 characters")
        String address,
        @NotBlank(message = "Password is required")
        String password) {

    public RegistrationRequest {
        if (fullName != null) {
            fullName = fullName.trim();
        }
        if (nic != null) {
            nic = nic.trim().toUpperCase(Locale.ROOT);
        }
        if (dateOfBirth != null) {
            dateOfBirth = dateOfBirth.trim();
        }
        if (gender != null) {
            gender = gender.trim().toUpperCase(Locale.ROOT);
        }
        if (phone != null) {
            phone = phone.trim();
        }
        if (email != null) {
            email = email.trim();
        }
        if (address != null) {
            address = address.trim();
        }
    }
}
