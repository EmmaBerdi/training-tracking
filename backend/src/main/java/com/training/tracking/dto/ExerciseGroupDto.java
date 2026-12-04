package com.training.tracking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A superset or circuit of a block; its exercises point at it by {@link #id}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExerciseGroupDto(
        @NotBlank @Size(max = 32) String id,
        /** The pause after each round, in seconds; null runs no rest timer. */
        @Min(0) @Max(MAX_REST_SEC) Integer restSec
) {

    /** Mirrors the CHECK on {@code exercise_group.rest_sec}. */
    public static final int MAX_REST_SEC = 600;
}
