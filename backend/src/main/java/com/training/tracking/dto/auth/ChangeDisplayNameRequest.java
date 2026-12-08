package com.training.tracking.dto.auth;

import jakarta.validation.constraints.Size;

/** A blank or missing name removes it, so the account shows its address instead. */
public record ChangeDisplayNameRequest(@Size(max = 255) String displayName) {
    public ChangeDisplayNameRequest {
        displayName = displayName == null || displayName.isBlank() ? null : displayName.trim();
    }
}
