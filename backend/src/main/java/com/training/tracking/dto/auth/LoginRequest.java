package com.training.tracking.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** No {@link BcryptLength} on the password: one set before that limit still has to log in. */
public record LoginRequest(
        @NotBlank @Size(max = 255) String email,
        @NotBlank @Size(max = 255) String password
) {
    public LoginRequest {
        email = Emails.normalize(email);
    }
}
