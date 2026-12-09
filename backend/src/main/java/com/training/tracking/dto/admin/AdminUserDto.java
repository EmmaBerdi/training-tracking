package com.training.tracking.dto.admin;

import java.time.Instant;
import java.util.UUID;

/**
 * What an admin may see of an account: its metadata, never its plans, logs or images.
 *
 * @param invitationExpiresAt when the newest invitation runs out, for an account still invited;
 *                            otherwise null
 * @param deletionDueAt       when an account its owner deleted is removed for good; otherwise null
 */
public record AdminUserDto(
        UUID id,
        String email,
        String displayName,
        String status,
        boolean admin,
        Instant createdAt,
        Instant lastLoginAt,
        Instant invitationExpiresAt,
        Instant deletionDueAt
) {
}
