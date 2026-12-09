package com.training.tracking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * The plans to print, by the client's day key: plan rows are recreated on every save, so their own
 * ids don't last. Capped because each one costs render time on the Pi.
 *
 * @param warmup     print the warm-up list on every plan
 * @param notes      print notes, descriptions and step texts
 * @param logColumns give every exercise empty boxes to log its sets by hand
 */
public record PlanExportRequest(
        @NotEmpty @Size(max = MAX_PLANS) List<@NotBlank @Size(max = 16) String> dayKeys,
        boolean warmup,
        boolean notes,
        boolean logColumns
) {

    public static final int MAX_PLANS = 50;
}
