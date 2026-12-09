package com.training.tracking.dto;

import java.util.UUID;

/**
 * @param key    the default's key, which blocks of clients that predate kind ids still send; null on an own kind
 * @param custom whether the account owns it, and so may rename, recolour and delete it
 */
public record BlockKindDto(
        UUID id,
        String key,
        String label,
        String color,
        boolean custom
) {
}
