package com.training.tracking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreatePlannedSessionRequest(
        @NotBlank String date,
        String time,
        @NotNull UUID sessionTypeId,
        String dayId,
        @Size(max = MAX_NOTES) String notes
) {
    /** The longest note of a planned session or a series, the same as an exercise's note. */
    public static final int MAX_NOTES = 2000;
}
