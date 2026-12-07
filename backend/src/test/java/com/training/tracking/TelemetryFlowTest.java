package com.training.tracking;

import com.training.tracking.dto.CalendarFeedDto;
import com.training.tracking.repository.UserRepository;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What reaches the backend's spans and metrics: route templates, never the secret or the ids a path
 * carries, and no SQL bind values. Runs with the OpenTelemetry SDK on, but spans go to memory
 * instead of an OTLP endpoint.
 */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.opentelemetry.enabled=true",
        "management.tracing.export.otlp.enabled=false",
        "management.opentelemetry.tracing.sampler=always_on",
        "management.observations.enable.spring.security=false",
        // The test's own HTTP client would be observed too; the app makes no outgoing HTTP calls.
        "management.observations.enable.http.client.requests=false"})
class TelemetryFlowTest {

    private static final InMemorySpanExporter SPANS = InMemorySpanExporter.create();
    private static final String EMAIL = "telemetry@example.com";
    private static final String FEED_ROUTE = "/api/calendar/{token}.ics";
    private static final AttributeKey<String> HTTP_ROUTE = AttributeKey.stringKey("http.route");

    @TestConfiguration
    static class InMemorySpans {

        /** Exports each span as it ends, so a test needn't wait for the batch processor. */
        @Bean
        SpanProcessor inMemorySpanProcessor() {
            return SimpleSpanProcessor.create(SPANS);
        }
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void pathSecretsIdsAndBindValuesStayOutOfSpansAndMetrics() throws InterruptedException {
        TestAccounts.create(userRepository, passwordEncoder, EMAIL, "password");
        TestAccounts.Session session = TestAccounts.login(restTemplate, EMAIL, "password");
        String feedPath = URI.create(createFeed(session).url()).getPath();
        String token = feedPath.substring(feedPath.lastIndexOf('/') + 1, feedPath.length() - ".ics".length());
        String id = UUID.randomUUID().toString();

        assertThat(restTemplate.getForEntity(feedPath, String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        restTemplate.exchange("/api/planned-sessions/" + id, HttpMethod.DELETE,
                new HttpEntity<>(bearer(session)), String.class);

        SpanData feedSpan = awaitServerSpan(FEED_ROUTE);
        assertThat(feedSpan.getName()).isEqualTo("GET " + FEED_ROUTE);
        SpanData deleteSpan = awaitServerSpan("/api/planned-sessions/{id}");
        assertThat(deleteSpan.getName()).isEqualTo("DELETE /api/planned-sessions/{id}");

        List<SpanData> feedQueries = SPANS.getFinishedSpanItems().stream()
                .filter(span -> span.getTraceId().equals(feedSpan.getTraceId()))
                .filter(span -> span.getAttributes().get(AttributeKey.stringKey("db.query.text")) != null)
                .toList();
        assertThat(feedQueries).as("JDBC spans in the feed request's trace").isNotEmpty();

        for (SpanData span : SPANS.getFinishedSpanItems()) {
            assertThat(span.getAttributes().asMap().keySet())
                    .extracting(AttributeKey::getKey)
                    .doesNotContain("url.path", "url.full", "url.query", "http.url", "jdbc.params[0]");
            Stream.concat(Stream.of(span.getName()),
                            span.getAttributes().asMap().values().stream().map(String::valueOf))
                    .forEach(value -> assertThat(value)
                            .as("span %s", span.getName())
                            .doesNotContain(token, id, EMAIL));
        }

        List<Meter> requestMeters = meterRegistry.find("http.server.request.duration").meters().stream().toList();
        assertThat(requestMeters).extracting(meter -> meter.getId().getTag("http.route")).contains(FEED_ROUTE);
        for (Meter meter : meterRegistry.getMeters()) {
            for (Tag tag : meter.getId().getTags()) {
                assertThat(tag.getValue()).as("meter %s", meter.getId()).doesNotContain(token, id, EMAIL);
            }
        }
    }

    /** The server span ends just after the response is sent, so it may still be on its way. */
    private static SpanData awaitServerSpan(String route) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        while (Instant.now().isBefore(deadline)) {
            for (SpanData span : SPANS.getFinishedSpanItems()) {
                if (span.getKind() == SpanKind.SERVER && route.equals(span.getAttributes().get(HTTP_ROUTE))) {
                    return span;
                }
            }
            Thread.sleep(20);
        }
        throw new AssertionError("no server span for " + route + " in " + SPANS.getFinishedSpanItems());
    }

    private CalendarFeedDto createFeed(TestAccounts.Session session) {
        ResponseEntity<CalendarFeedDto> res = restTemplate.exchange("/api/account/calendar-feed", HttpMethod.POST,
                new HttpEntity<>(bearer(session)), CalendarFeedDto.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        return res.getBody();
    }

    private static HttpHeaders bearer(TestAccounts.Session session) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return headers;
    }
}
