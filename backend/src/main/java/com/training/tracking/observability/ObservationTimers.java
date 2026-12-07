package com.training.tracking.observability;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;

import java.util.Collection;

/**
 * Registers the timer an observation records into at zero, once per outcome, as {@link LabeledCounter}
 * does for counters: a series that first shows up already at 1 has no {@code increase()} in
 * Prometheus, so the first failure after a restart would slip past the alerts.
 */
public final class ObservationTimers {

    private ObservationTimers() {
    }

    /** @param tags the observation's other low-cardinality key values, fixed for these series */
    public static void registerAtZero(MeterRegistry registry, String name, Tags tags, Collection<String> outcomes) {
        for (String outcome : outcomes) {
            Timer.builder(name).tags(tags).tag(Outcomes.LABEL, outcome).register(registry);
        }
    }
}
