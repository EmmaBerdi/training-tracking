package com.training.tracking.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A new password is required: whoever deleted the account may have known the old one. */
public record RestoreAccountRequest(
        @NotBlank @Size(max = 255) String token,
        @NotBlank @Size(min = 8) @BcryptLength String newPassword
) {
}
