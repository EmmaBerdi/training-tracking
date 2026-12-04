package com.training.tracking.dto;

import java.util.List;
import java.util.UUID;

public record IntervalTimerDto(
        UUID id,
        String name,
        int prepareSec,
        List<TimerStepDto> steps
) {
}
