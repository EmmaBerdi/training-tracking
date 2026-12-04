package com.training.tracking.dto;

import java.util.UUID;

public record SessionTypeDto(
        UUID id,
        String label,
        String color,
        String icon,
        boolean custom
) {
}
