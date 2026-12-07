package com.training.tracking.service;

import com.training.tracking.observability.LabeledCounter;
import com.training.tracking.observability.Outcomes;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Counts photo uploads, the users' own and the admins' library photos alike. A body over the
 * multipart limit never reaches {@link ExerciseImageService}, so the web layer counts that one.
 */
@Component
public class ImageUploadMetrics {

    static final String METRIC = "images.upload";
    public static final String TOO_LARGE = "too_large";
    public static final String INVALID = "invalid";
    public static final String QUOTA = "quota";

    private final LabeledCounter uploads;

    public ImageUploadMetrics(MeterRegistry meterRegistry) {
        this.uploads = new LabeledCounter(meterRegistry, METRIC, "Photo uploads, by outcome", "{file}",
                Outcomes.LABEL, List.of(Outcomes.SUCCESS, TOO_LARGE, INVALID, QUOTA, Outcomes.ERROR));
    }

    public void record(String outcome) {
        uploads.increment(outcome);
    }
}
