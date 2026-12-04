package com.training.tracking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import static com.training.tracking.dto.CreatePlannedSessionRequest.MAX_NOTES;

public record UpdatePlannedSessionRequest(
        @NotNull Long sessionTypeId,
        String dayId,
        @Size(max = MAX_NOTES) String notes,
        /** 'one' (default) or 'future'; only meaningful for an occurrence of a series. */
        String scope
) {
}
