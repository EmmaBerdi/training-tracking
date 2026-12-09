package com.training.tracking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A new own kind, or the new name and colour of one. */
public record BlockKindRequest(
        @NotBlank @Size(max = 64) String label,
        /** What a colour input gives; the client and the PDF put it into a style, so nothing else gets in. */
        @NotNull @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "must be a #rrggbb colour") String color
) {
}
