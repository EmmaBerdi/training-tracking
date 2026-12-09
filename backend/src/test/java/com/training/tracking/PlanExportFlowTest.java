package com.training.tracking;

import com.training.tracking.dto.BlockDto;
import com.training.tracking.dto.BlockKindDto;
import com.training.tracking.dto.BlockKindRequest;
import com.training.tracking.dto.CreateSessionTypeRequest;
import com.training.tracking.dto.DayDto;
import com.training.tracking.dto.ExerciseDto;
import com.training.tracking.dto.PlanDto;
import com.training.tracking.dto.PlanExportRequest;
import com.training.tracking.dto.SessionTypeDto;
import com.training.tracking.dto.StateDto;
import com.training.tracking.repository.UserRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The plan PDF through the real filter chain: who may export what, and that a PDF comes back. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PlanExportFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void theChosenPlansComeBackAsAPdfDownload() throws IOException {
        TestAccounts.Session session = createAccount("export-own@example.com");
        savePlans(session, day("ok1", "Oberkörper", "Bankdrücken"), day("uk1", "Unterkörper", "Kniebeuge"));

        ResponseEntity<byte[]> res = export(session, new PlanExportRequest(List.of("ok1"), true, true, true));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(res.getHeaders().getContentDisposition().isAttachment()).isTrue();
        assertThat(res.getHeaders().getContentDisposition().getFilename()).matches("Trainingsplaene-\\d{4}-\\d{2}-\\d{2}\\.pdf");
        assertThat(res.getHeaders().getCacheControl()).contains("no-store");
        String text = text(res.getBody());
        assertThat(text).contains("Oberkörper", "Bankdrücken", "3 × 8", "Aufwärmen", "Hüfte kreisen");
        assertThat(text).doesNotContain("Unterkörper").doesNotContain("Kniebeuge");
    }

    @Test
    void aBlockPrintsUnderItsKindsLabel() throws IOException {
        TestAccounts.Session session = createAccount("export-kinds@example.com");
        UUID plyo = restTemplate.postForEntity("/api/block-kinds",
                new HttpEntity<>(new BlockKindRequest("Plyometrie", "#aa00ff"), bearer(session)),
                BlockKindDto.class).getBody().id();
        savePlans(session, withKind(day("ok1", "Oberkörper", "Box Jump"), plyo), day("uk1", "Unterkörper", "Kniebeuge"));

        String text = text(export(session, request("ok1", "uk1")).getBody());

        assertThat(text).contains("Hauptteil · Plyometrie", "Hauptteil · Kraft");
    }

    @Test
    void anotherAccountsPlanIsRefusedLikeAnUnknownOne() throws IOException {
        TestAccounts.Session owner = createAccount("export-owner@example.com");
        savePlans(owner, day("geheim", "Geheimplan", "Geheimübung"));
        TestAccounts.Session other = createAccount("export-other@example.com");
        savePlans(other, day("eigen", "Eigener Plan", "Rudern"));

        assertThat(export(other, request("geheim")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(export(other, request("eigen", "geheim")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(export(other, request("gibtsnicht")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<byte[]> own = export(other, request("eigen", "eigen"));
        assertThat(own.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(text(own.getBody())).contains("Eigener Plan").doesNotContain("Geheim");
    }

    @Test
    void anEmptyOrOversizedChoiceIsRefused() {
        TestAccounts.Session session = createAccount("export-limits@example.com");

        assertThat(export(session, new PlanExportRequest(List.of(), false, false, false)).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        List<String> tooMany = Collections.nCopies(PlanExportRequest.MAX_PLANS + 1, "ok1");
        assertThat(export(session, new PlanExportRequest(tooMany, false, false, false)).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void exportingNeedsALogin() {
        assertThat(restTemplate.postForEntity("/api/plans/export", request("ok1"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private TestAccounts.Session createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        return TestAccounts.login(restTemplate, email, "password");
    }

    private void savePlans(TestAccounts.Session session, DayDto... days) {
        UUID typeId = restTemplate.postForEntity("/api/session-types",
                new HttpEntity<>(new CreateSessionTypeRequest("Kraft", null, null), bearer(session)),
                SessionTypeDto.class).getBody().id();
        List<DayDto> typed = List.of(days).stream()
                .map(d -> new DayDto(d.id(), d.shortLabel(), typeId, d.title(), d.blocks()))
                .toList();
        ResponseEntity<String> res = restTemplate.exchange("/api/state", HttpMethod.PUT,
                new HttpEntity<>(new StateDto(new PlanDto(List.of("Hüfte kreisen"), typed), List.of(), null),
                        bearer(session)), String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    /** A plan with one block of one exercise; its session type is filled in when saved. */
    private static DayDto day(String key, String title, String exercise) {
        ExerciseDto ex = new ExerciseDto(key + "-x", exercise, "kg", false, 3, null, null, "8", null, null,
                null, null, null, null, null, 1, null, 90);
        return new DayDto(key, key.toUpperCase(), UUID.randomUUID(), title,
                List.of(new BlockDto("kraft", null, "Hauptteil", List.of(ex), null)));
    }

    /** The same plan with its block under the kind of this id instead. */
    private static DayDto withKind(DayDto day, UUID kindId) {
        BlockDto block = day.blocks().getFirst();
        return new DayDto(day.id(), day.shortLabel(), day.sessionTypeId(), day.title(),
                List.of(new BlockDto(null, kindId, block.name(), block.ex(), null)));
    }

    private static PlanExportRequest request(String... dayKeys) {
        return new PlanExportRequest(List.of(dayKeys), false, false, false);
    }

    private ResponseEntity<byte[]> export(TestAccounts.Session session, PlanExportRequest request) {
        return restTemplate.postForEntity("/api/plans/export", new HttpEntity<>(request, bearer(session)), byte[].class);
    }

    private static String text(byte[] pdf) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc);
        }
    }

    private static HttpHeaders bearer(TestAccounts.Session session) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return headers;
    }
}
