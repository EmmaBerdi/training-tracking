package com.training.tracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record DayDto(
        @NotBlank @Size(max = 16) String id,
        @JsonProperty("short") @NotBlank @Size(max = 32) String shortLabel,
        @NotNull UUID sessionTypeId,
        @NotBlank @Size(max = 255) String title,
        List<@Valid BlockDto> blocks
) {
}
