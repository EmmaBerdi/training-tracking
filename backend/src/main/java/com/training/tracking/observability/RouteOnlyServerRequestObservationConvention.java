package com.training.tracking.observability;

import io.micrometer.common.KeyValues;
import org.springframework.http.server.observation.OpenTelemetryServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * The OpenTelemetry HTTP server conventions without {@code url.path}. A request is known by its
 * route template ({@code http.route}, also in the span name) alone: the raw path holds the
 * calendar-feed token in {@code /api/calendar/{token}.ics}, and elsewhere the external ids that
 * identify a user's rows.
 */
public class RouteOnlyServerRequestObservationConvention extends OpenTelemetryServerRequestObservationConvention {

    @Override
    public KeyValues getHighCardinalityKeyValues(ServerRequestObservationContext context) {
        return KeyValues.of(methodOriginal(context));
    }
}
