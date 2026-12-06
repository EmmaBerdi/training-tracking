package com.training.tracking.observability;

import com.training.tracking.service.Mailer;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.ObservationView;
import net.ttddyy.observation.tracing.DataSourceBaseContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationConvention;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Set;

/** What the backend's traces and metrics record; export itself is set up in application.yml. */
@Configuration(proxyBeanMethods = false)
public class TelemetryConfig {

    private static final String ERROR_TAG = "error";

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

    @Bean
    WebMvcConfigurer stateSaveObservation(ObservationRegistry observationRegistry) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new StateSaveObservationInterceptor(observationRegistry))
                        .addPathPatterns(StateSaveObservationInterceptor.PATH);
            }
        };
    }

    /**
     * Micrometer tags every observation's timer with {@code error}; these timers already say how
     * it went in their {@code outcome} label, so the tag would only add series. Their spans keep
     * the error.
     */
    @Bean
    MeterFilter noErrorTagWhereOutcomeSaysIt() {
        Set<String> outcomeTimers = Set.of(Mailer.OBSERVATION, StateSaveObservationInterceptor.OBSERVATION);
        return new MeterFilter() {
            @Override
            public Meter.Id map(Meter.Id id) {
                if (!outcomeTimers.contains(id.getName())) {
                    return id;
                }
                return id.replaceTags(id.getTags().stream().filter(tag -> !ERROR_TAG.equals(tag.getKey())).toList());
            }
        };
    }

    private static boolean hasParent(Observation.Context context) {
        ObservationView parent = context.getParentObservation();
        return parent != null && !(parent instanceof Observation observation && observation.isNoop());
    }
}
