package com.training.tracking.observability;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;

/**
 * Times plan saves ({@code PUT /api/state}) by outcome, as a span and a timer. An interceptor rather
 * than code in the controller: a body that fails to bind or breaks a {@code @Valid} constraint is
 * refused before the controller runs, and counts as {@code invalid} too.
 */
public class StateSaveObservationInterceptor implements HandlerInterceptor {

    static final String PATH = "/api/state";
    static final String OBSERVATION = "state.save";
    /** Another device saved first (409); the client merges and saves again. */
    static final String CONFLICT = "conflict";
    static final String INVALID = "invalid";

    private static final String OBSERVATION_ATTRIBUTE = StateSaveObservationInterceptor.class.getName() + ".observation";
    private static final String SCOPE_ATTRIBUTE = StateSaveObservationInterceptor.class.getName() + ".scope";

    private final ObservationRegistry observationRegistry;

    public StateSaveObservationInterceptor(ObservationRegistry observationRegistry, MeterRegistry meterRegistry) {
        this.observationRegistry = observationRegistry;
        ObservationTimers.registerAtZero(meterRegistry, OBSERVATION, Tags.empty(),
                List.of(Outcomes.SUCCESS, CONFLICT, INVALID, Outcomes.ERROR));
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("PUT".equals(request.getMethod())) {
            Observation observation = Observation.createNotStarted(OBSERVATION, observationRegistry).start();
            request.setAttribute(OBSERVATION_ATTRIBUTE, observation);
            // So the save's JDBC spans hang under this one rather than beside it.
            request.setAttribute(SCOPE_ATTRIBUTE, observation.openScope());
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception ex) {
        if (!(request.getAttribute(OBSERVATION_ATTRIBUTE) instanceof Observation observation)) {
            return;
        }
        ((Observation.Scope) request.getAttribute(SCOPE_ATTRIBUTE)).close();
        if (ex != null) {
            observation.error(ex);
        }
        observation.lowCardinalityKeyValue(Outcomes.LABEL, outcome(response.getStatus(), ex)).stop();
    }

    /** By then an exception a resolver handled has set the status; one still passed in had none. */
    private static String outcome(int status, Exception ex) {
        if (ex != null || status >= 500) {
            return Outcomes.ERROR;
        }
        if (status == HttpStatus.CONFLICT.value()) {
            return CONFLICT;
        }
        return status >= 400 ? INVALID : Outcomes.SUCCESS;
    }
}
