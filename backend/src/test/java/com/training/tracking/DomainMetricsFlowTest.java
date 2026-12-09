package com.training.tracking;

import com.training.tracking.domain.ExerciseImage;
import com.training.tracking.dto.PlanDto;
import com.training.tracking.dto.StateDto;
import com.training.tracking.dto.StateRevisionDto;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.service.MailContent;
import com.training.tracking.service.Mailer;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

/**
 * The domain metrics as the export sees them: names, the full label set and nothing more, counted
 * through the real request path. Counts are compared before and after, since the context is shared.
 */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.mail.host=localhost",
        "app.images.max-count=1"})
class DomainMetricsFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private Mailer mailer;

    @MockitoBean
    private JavaMailSender mailSender;

    private TestAccounts.Session session;

    @BeforeEach
    void signIn() {
        String email = "metrics-" + UUID.randomUUID() + "@example.com";
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        session = TestAccounts.login(restTemplate, email, "password");
    }

    @Test
    void planSavesAreTimedByOutcome() {
        assertThat(meterRegistry.find("state.save").timers())
                .extracting(timer -> timer.getId().getTag("outcome"))
                .containsExactlyInAnyOrder("success", "conflict", "invalid", "error");
        long success = saves("success");
        long conflict = saves("conflict");
        long invalid = saves("invalid");

        assertThat(putState(state(0L)).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(putState(state(0L)).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        // Refused by @Valid before the controller runs: a warmup line over 500 characters.
        assertThat(putState(new StateDto(new PlanDto(List.of("x".repeat(501)), List.of()), List.of(), null))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        // Refused while the body is read.
        assertThat(putState("{not json").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        // Reading the state is no save.
        restTemplate.exchange("/api/state", HttpMethod.GET, new HttpEntity<>(bearer()), String.class);

        assertThat(saves("success")).isEqualTo(success + 1);
        assertThat(saves("conflict")).isEqualTo(conflict + 1);
        assertThat(saves("invalid")).isEqualTo(invalid + 2);
        assertThat(meterRegistry.find("state.save").timers())
                .allSatisfy(timer -> assertThat(tagKeys(timer)).containsExactly("outcome"));
    }

    @Test
    void uploadsAreCountedByOutcome() throws IOException, InterruptedException {
        assertThat(meterRegistry.find("images.upload").counters())
                .extracting(counter -> counter.getId().getTag("outcome"))
                .containsExactlyInAnyOrder("success", "too_large", "invalid", "quota", "error");
        long success = uploads("success");
        long tooLarge = uploads("too_large");
        long invalid = uploads("invalid");
        long quota = uploads("quota");

        assertThat(upload(jpeg()).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        // app.images.max-count=1, and the first one is spared by the sweep for an hour.
        assertThat(upload(jpeg()).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(upload("kein Bild".getBytes(StandardCharsets.UTF_8)).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        // Over ExerciseImage.MAX_BYTES but under the multipart limit: the service refuses it.
        assertThat(upload(new byte[ExerciseImage.MAX_BYTES + 1]).getStatusCode())
                .isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        // Over the 3 MB multipart limit: refused before any controller runs.
        assertThat(uploadOverTheMultipartLimit()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE.value());

        assertThat(uploads("success")).isEqualTo(success + 1);
        assertThat(uploads("quota")).isEqualTo(quota + 1);
        assertThat(uploads("invalid")).isEqualTo(invalid + 1);
        assertThat(uploads("too_large")).isEqualTo(tooLarge + 2);
    }

    @Test
    void mailsAreTimedByKindAndOutcomeWithoutAnErrorLabel() {
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
        MailContent content = new MailContent("Training: Test", "Test", List.of("Hallo,"),
                new MailContent.Code("123456"), "Gültig für 15 Minuten.", "Kleingedrucktes");

        long success = mails("reset", "success");
        long error = mails("invitation", "error");

        doNothing().when(mailSender).send(any(MimeMessage.class));
        for (Mailer.Kind kind : Mailer.Kind.values()) {
            assertThat(mailer.send("user@example.com", kind, content)).isTrue();
        }
        doThrow(new MailSendException("down")).when(mailSender).send(any(MimeMessage.class));
        assertThat(mailer.send("user@example.com", Mailer.Kind.INVITATION, content)).isFalse();

        assertThat(mails("reset", "success")).isEqualTo(success + 1);
        assertThat(mails("invitation", "error")).isEqualTo(error + 1);
        // One series per kind and outcome, registered at zero on startup and reused by the
        // observation rather than duplicated.
        assertThat(meterRegistry.find(Mailer.OBSERVATION).timers())
                .hasSize(Mailer.Kind.values().length * 2)
                .allSatisfy(timer -> assertThat(tagKeys(timer)).containsExactlyInAnyOrder("kind", "outcome"))
                .extracting(timer -> timer.getId().getTag("kind"))
                .containsOnly("reset", "invitation", "email_change", "email_change_notice", "account_deletion");
    }

    private long saves(String outcome) {
        Timer timer = meterRegistry.find("state.save").tag("outcome", outcome).timer();
        return timer == null ? 0 : timer.count();
    }

    private long uploads(String outcome) {
        return (long) meterRegistry.get("images.upload").tag("outcome", outcome).counter().count();
    }

    private long mails(String kind, String outcome) {
        Timer timer = meterRegistry.find(Mailer.OBSERVATION).tag("kind", kind).tag("outcome", outcome).timer();
        return timer == null ? 0 : timer.count();
    }

    private static List<String> tagKeys(Meter meter) {
        return meter.getId().getTags().stream().map(Tag::getKey).toList();
    }

    private static StateDto state(Long revision) {
        return new StateDto(new PlanDto(List.of("Hüfte kreisen"), List.of()), List.of(), revision);
    }

    private ResponseEntity<String> putState(Object body) {
        HttpHeaders headers = bearer();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange("/api/state", HttpMethod.PUT, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> upload(byte[] bytes) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "setup.jpg";
            }
        });
        HttpHeaders headers = bearer();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return restTemplate.exchange("/api/exercise-images", HttpMethod.POST, new HttpEntity<>(form, headers),
                String.class);
    }

    /**
     * Sent chunked: given a Content-Length over the limit, Tomcat answers before reading any of the
     * body, finds more left unread than it swallows (server.tomcat.max-swallow-size, 2 MB) and drops
     * the connection, so the 413 is often lost. Chunked, the limit trips only once 3 MB are read and
     * the remaining half MB is swallowed.
     */
    private int uploadOverTheMultipartLimit() throws IOException, InterruptedException {
        String boundary = "metrics-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; "
                + "filename=\"setup.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(new byte[3 * 1024 * 1024 + 512 * 1024]);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create(restTemplate.getRootUri() + "/api/exercise-images"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken())
                .header(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body.toByteArray())))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }

    private HttpHeaders bearer() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return headers;
    }

    private static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        return out.toByteArray();
    }
}
