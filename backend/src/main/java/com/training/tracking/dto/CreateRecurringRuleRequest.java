package com.training.tracking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

import static com.training.tracking.dto.CreatePlannedSessionRequest.MAX_NOTES;

public record CreateRecurringRuleRequest(
        @NotNull UUID sessionTypeId,
        String dayId,
        String time,
        @Size(max = MAX_NOTES) String notes,
        @NotBlank String pattern,
        Integer weekdays,
        Integer intervalDays,
        Integer intervalWeeks,
        @NotBlank String startDate,
        String endDate,
        String planMode,
        List<RulePlanEntry> plans
) implements RecurringRuleDefinition {
}
