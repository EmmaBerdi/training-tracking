package com.training.tracking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** The library photos of a built-in entry, in display order; empty removes them all. */
public record LibraryPhotosRequest(
        @NotNull @Size(max = ExerciseDto.MAX_IMAGES) List<@NotBlank @Size(max = 36) String> imageIds
) {
}
