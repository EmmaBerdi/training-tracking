package com.training.tracking.dto;

import java.time.Instant;

public record CalendarFeedDto(
        /** Only right after the link was made: the token is stored hashed and can't be shown again. */
        String url,
        Instant createdAt
) {
}
