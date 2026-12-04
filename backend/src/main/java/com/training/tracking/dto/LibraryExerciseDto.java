package com.training.tracking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.UUID;

/**
 * A library entry as the picker shows it; picking one copies the exercise fields into the plan.
 * No flag names anyone: a shared entry doesn't say whose it is.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LibraryExerciseDto(
        UUID id,
        String name,
        String type,
        boolean uni,
        String blockKind,
        Integer sets,
        String reps,
        String description,
        /** The caller's own entry, which they may edit and delete. */
        boolean own,
        /** From the dataset, for everyone; an admin may change its photos. */
        boolean builtIn,
        /** Seen by every user; for an entry that isn't the caller's own, someone else shared it. */
        boolean shared,
        /** The caller may delete it: their own, or, for an admin, one someone else shared. */
        boolean removable,
        /** How many setup photos picking the entry brings along. */
        int imageCount,
        /**
         * The photos themselves where the caller can read them: on their own entry, and a built-in
         * entry's library photos. Another user's are copied to them on picking it, and can't be read
         * before.
         */
        List<String> imageIds
) {
}
