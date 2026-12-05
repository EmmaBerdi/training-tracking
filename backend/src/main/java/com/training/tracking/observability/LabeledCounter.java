package com.training.tracking.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * A counter with one label whose values are a closed set. Every value's series is registered at
 * zero up front: a series that first shows up already at 1 has no increase in Prometheus, so the
 * first token reuse or throttled client would slip past {@code increase()} and the alerts.
 */
public final class LabeledCounter {

    private final Map<String, Counter> counters = new HashMap<>();

    public LabeledCounter(MeterRegistry registry, String name, String description, String unit,
                          String label, Collection<String> values) {
        for (String value : values) {
            counters.put(value, Counter.builder(name)
                    .description(description)
                    .baseUnit(unit)
                    .tag(label, value)
                    .register(registry));
        }
    }

    public void increment(String value) {
        increment(value, 1);
    }

    public void increment(String value, double amount) {
        Counter counter = counters.get(value);
        if (counter == null) {
            throw new IllegalArgumentException("not one of this counter's label values: " + value);
        }
        counter.increment(amount);
    }
}
