package com.medichannel.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** AD-03 (proposed — pending TL-01 approval): replace an ADMIN-issued temporary password. */
public record FirstLoginPasswordChangeRequest(
        @NotBlank @Size(max = 254) String email,
        @NotBlank @Size(max = 128) String temporaryPassword,
        @NotBlank @Size(max = 128) String newPassword) {

    @Override
    public String toString() {
        return "FirstLoginPasswordChangeRequest[email=[REDACTED], temporaryPassword=[REDACTED], "
                + "newPassword=[REDACTED]]";
    }
}
