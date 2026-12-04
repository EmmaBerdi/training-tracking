package com.training.tracking.dto;

import java.util.UUID;

public record PlannedSessionDto(
        UUID id,
        String date,
        String time,
        UUID sessionTypeId,
        String dayId,
        String status,
        String notes,
        /** Set when this session is an occurrence of a series; drives the scope prompt in the UI. */
        UUID ruleId,
        /** True when that series rotates its plans, so skipping asks whether to carry the plan over. */
        boolean rotating
) {
}
