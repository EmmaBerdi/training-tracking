package com.training.tracking.dto.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * One signed-in device of the caller's account.
 *
 * @param id           the session's refresh-token family, which ending it takes
 * @param userAgent    what the browser said it was at its last refresh; null if it said nothing
 * @param startedAt    the login that began it
 * @param lastActiveAt its last refresh, or the login when it never refreshed
 * @param current      the session the request itself was made from
 */
public record AccountSessionDto(
        UUID id,
        String userAgent,
        Instant startedAt,
        Instant lastActiveAt,
        boolean current
) {
}
