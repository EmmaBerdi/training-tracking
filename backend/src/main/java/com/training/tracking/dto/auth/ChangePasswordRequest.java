package com.training.tracking.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank @Size(max = 255) String currentPassword,
        @NotBlank @Size(min = 8) @BcryptLength String newPassword
) {
}
