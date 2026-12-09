package com.training.tracking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

import static com.training.tracking.dto.CreatePlannedSessionRequest.MAX_NOTES;

/**
 * Redefines a series from {@code from} onwards (default: today). Occurrences before that date keep
 * the definition they were generated with, which is what "ab hier" means everywhere else too.
 */
public record UpdateRecurringRuleRequest(
        @NotNull UUID sessionTypeId,
        String dayId,
        String time,
        @Size(max = MAX_NOTES) String notes,
        @NotBlank String pattern,
        Integer weekdays,
        Integer intervalDays,
        Integer intervalWeeks,
        String from,
        String endDate,
        String planMode,
        List<RulePlanEntry> plans
) implements RecurringRuleDefinition {
}
