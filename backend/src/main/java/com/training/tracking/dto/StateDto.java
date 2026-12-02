package com.training.tracking.dto;

import jakarta.validation.Valid;

import java.util.List;

/**
 * {@code revision} is the save count the state was read at. On a PUT it is the revision the edits
 * are based on; null skips the check, for a client that predates it.
 */
public record StateDto(
        @Valid PlanDto plan,
        List<@Valid SessionDto> logs,
        Long revision
) {
}
