package com.training.tracking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExerciseDto(
        @NotBlank @Size(max = 32) String id,
        @NotNull @Size(max = 255) String name,
        @NotNull @Pattern(regexp = "kg|band|sek|bw|cm|m|min|kcal|interval", message = "must be a known exercise type")
        String type,
        boolean uni,
        @Min(0) @Max(99) Integer sets,
        @Min(0) @Max(99) Integer setsL,
        @Min(0) @Max(99) Integer setsR,
        @NotNull @Size(max = 64) String reps,
        @Size(max = 2000) String note,
        @Size(max = 20000) String desc,
        @Size(max = MAX_IMAGES) List<@NotBlank @Size(max = 36) String> imageIds,
        /**
         * The single photo of clients that predate {@link #imageIds}, and the first photo for them on
         * the way out. An installed PWA can run the old code until it next reloads, and its save
         * would otherwise drop every picture it doesn't know how to send.
         */
        @Size(max = 36) String imageId,
        /**
         * The planned progression, in order; empty without one. Null only from a client that
         * predates steps, whose save keeps the stored ones — see {@code StateService#saveState}.
         */
        @Size(max = MAX_STEPS) List<@Valid @NotNull ExerciseStepDto> steps,
        /** Index into {@link #steps} of the step the exercise is at; null without steps. */
        @Min(0) Integer step,
        /** The interval timer this exercise runs; must be one of the caller's. */
        UUID timerId,
        /**
         * Planned warm-up sets before the working sets; null when there are none. Also null from a
         * client that predates warm-up sets, whose save keeps the stored count, as with {@link #steps}.
         */
        @Min(0) @Max(MAX_WARMUP_SETS) Integer warmupSets,
        /** The id of the {@link BlockDto#groups} entry this exercise is done in turns with; null when alone. */
        @Size(max = 32) String groupId,
        /**
         * The rest after each set, in seconds; null when there is none. Also null from a client that
         * predates it, whose save keeps the stored value, as with {@link #warmupSets}.
         */
        @Min(0) @Max(MAX_REST_SEC) Integer restSec
) {

    public static final int MAX_IMAGES = 10;
    /** Mirrors the CHECK on {@code exercise.warmup_sets}. */
    public static final int MAX_WARMUP_SETS = 10;
    /** Mirrors the CHECK on {@code exercise.rest_sec}. */
    public static final int MAX_REST_SEC = 600;
    public static final int MAX_STEPS = 20;

    /** The photos this exercise carries, whichever of the two fields the client sent them in. */
    public List<String> images() {
        if (imageIds != null) {
            return imageIds;
        }
        return imageId == null ? List.of() : List.of(imageId);
    }
}
