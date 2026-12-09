package com.training.tracking.dto.auth;

import java.time.Instant;

/** Fills the restore screen in, so the owner sees which account they are getting back and until when. */
public record AccountRestoreDto(String email, Instant deletionDueAt) {
}
