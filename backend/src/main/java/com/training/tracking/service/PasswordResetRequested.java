package com.training.tracking.service;

import java.time.Duration;
import java.util.UUID;

/**
 * A reset code was stored for {@code email}; {@link PasswordResetMailer} delivers it once committed.
 * {@code userExternalId} is what a log line names instead of the address.
 */
public record PasswordResetRequested(UUID userExternalId, String email, String code, Duration validFor) {
}
