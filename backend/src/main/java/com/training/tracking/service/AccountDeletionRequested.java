package com.training.tracking.service;

import java.time.Instant;

/**
 * An account was locked for deletion and a restore link stored; {@link AccountDeletionMailer}
 * delivers it once committed.
 */
public record AccountDeletionRequested(String email, String link, Instant deletionDueAt) {
}
