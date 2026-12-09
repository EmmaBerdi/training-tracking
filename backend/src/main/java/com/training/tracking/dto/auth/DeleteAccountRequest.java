package com.training.tracking.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The current password, so a device left signed in can't delete the account. */
public record DeleteAccountRequest(@NotBlank @Size(max = 255) String password) {
}
