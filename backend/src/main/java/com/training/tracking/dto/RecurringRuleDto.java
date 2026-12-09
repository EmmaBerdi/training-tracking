package com.training.tracking.dto;

import java.util.List;
import java.util.UUID;

public record RecurringRuleDto(
        UUID id,
        UUID sessionTypeId,
        String dayId,
        String time,
        String notes,
        String pattern,
        Integer weekdays,
        Integer intervalDays,
        Integer intervalWeeks,
        String startDate,
        String endDate,
        String planMode,
        List<RulePlanEntry> plans
) {
}
