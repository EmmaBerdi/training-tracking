package com.training.tracking.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * A user's own library entry, to create or replace. The limits match {@link ExerciseDto}'s, so an
 * entry always fits into a plan once picked; {@code interval} is missing because a timer belongs to
 * one user and can't be handed out with the entry.
 */
public record LibraryExerciseRequest(
        @NotBlank @Size(max = 255) String name,
        @NotNull @Pattern(regexp = "kg|band|sek|bw|cm|m|min|kcal", message = "must be a known exercise type")
        String type,
        boolean uni,
        @Pattern(regexp = "huefte|skill|kraft|explosiv|core|ausdauer", message = "must be a known block kind")
        String blockKind,
        @Min(0) @Max(99) Integer sets,
        @Size(max = 64) String reps,
        @Size(max = 20000) String description,
        /** Seen by every user of the instance, not only its owner. */
        boolean shared,
        /**
         * The setup photos in order, each one the caller's own. Null on an update keeps the entry's
         * current ones; on a create it means none.
         */
        @Size(max = ExerciseDto.MAX_IMAGES) List<@NotBlank @Size(max = 36) String> imageIds
) {
}
