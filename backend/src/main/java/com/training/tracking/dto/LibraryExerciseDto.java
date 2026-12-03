package com.training.tracking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A library entry as the picker shows it; picking one copies these fields into the plan. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LibraryExerciseDto(
        Long id,
        String name,
        String type,
        boolean uni,
        String blockKind,
        Integer sets,
        String reps,
        String description
) {
}
