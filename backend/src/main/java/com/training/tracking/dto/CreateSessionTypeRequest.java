package com.training.tracking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateSessionTypeRequest(
        @NotBlank @Size(max = 64) String label,
        /** What a colour input gives; the client puts it into a style, so nothing else gets in. */
        @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "must be a #rrggbb colour") String color,
        @Size(max = 32) String icon
) {
}
