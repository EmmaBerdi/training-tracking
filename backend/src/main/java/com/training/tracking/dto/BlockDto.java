package com.training.tracking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record BlockDto(
        /**
         * A default kind's key. The only way a client that predates {@link #kindId} names the kind,
         * and on the way out for every block of a default kind, so such a client still reads it.
         */
        @Pattern(regexp = "huefte|skill|kraft|explosiv|core|ausdauer", message = "must be a known block kind")
        String kind,
        /** The block's kind, a default or one of the caller's own; wins over {@link #kind}. */
        UUID kindId,
        /** May be blank: the editor lets a block be renamed to nothing without blocking the save. */
        @NotNull @Size(max = 255) String name,
        List<@Valid ExerciseDto> ex,
        /**
         * Its supersets and circuits; null when it has none. Also null from a client that predates
         * them, whose save keeps the stored ones — see {@code StateService#saveState}.
         */
        List<@Valid @NotNull ExerciseGroupDto> groups
) {
}
