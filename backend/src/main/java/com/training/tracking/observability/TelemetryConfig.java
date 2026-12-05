package com.training.tracking.observability;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationView;
import net.ttddyy.observation.tracing.DataSourceBaseContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationConvention;

/** What the backend's traces and metrics record; export itself is set up in application.yml. */
@Configuration(proxyBeanMethods = false)
public class TelemetryConfig {

    @Bean
    ServerRequestObservationConvention serverRequestObservationConvention() {
        return new RouteOnlyServerRequestObservationConvention();
    }

    /**
     * JDBC also runs outside any request or job: Liquibase and the importers at startup. Each
     * statement there would become a trace of its own with nothing to place it, so JDBC is observed
     * only inside another observation. A rejected connection hands its statements a no-op parent,
     * which counts as none.
     */
    @Bean
    ObservationPredicate jdbcOnlyWithinAnotherObservation() {
        return (name, context) -> !(context instanceof DataSourceBaseContext) || hasParent(context);
    }

    private static boolean hasParent(Observation.Context context) {
        ObservationView parent = context.getParentObservation();
        return parent != null && !(parent instanceof Observation observation && observation.isNoop());
    }
}
