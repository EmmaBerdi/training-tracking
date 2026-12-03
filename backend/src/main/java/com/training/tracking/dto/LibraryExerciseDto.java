package com.training.tracking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A library entry as the picker shows it; picking one copies the exercise fields into the plan.
 * Neither flag names anyone: a shared entry doesn't say whose it is.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LibraryExerciseDto(
        Long id,
        String name,
        String type,
        boolean uni,
        String blockKind,
        Integer sets,
        String reps,
        String description,
        /** The caller's own entry, which they may edit and delete. */
        boolean own,
        /** Seen by every user; for an entry that isn't the caller's own, someone else shared it. */
        boolean shared,
        /** The caller may delete it: their own, or, for an admin, one someone else shared. */
        boolean removable
) {
}
