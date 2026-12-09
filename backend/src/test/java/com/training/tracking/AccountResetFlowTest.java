package com.training.tracking;

import com.training.tracking.dto.BlockDto;
import com.training.tracking.dto.BlockKindDto;
import com.training.tracking.dto.BlockKindRequest;
import com.training.tracking.dto.CalendarFeedDto;
import com.training.tracking.dto.CreatePlannedSessionRequest;
import com.training.tracking.dto.CreateSessionTypeRequest;
import com.training.tracking.dto.DayDto;
import com.training.tracking.dto.PlanDto;
import com.training.tracking.dto.PlannedSessionDto;
import com.training.tracking.dto.SessionDto;
import com.training.tracking.dto.SessionTypeDto;
import com.training.tracking.dto.StateDto;
import com.training.tracking.dto.StateRevisionDto;
import com.training.tracking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A user starting over with an empty account, through the real filter chain like AuthFlowTest. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountResetFlowTest {

    private static final String FROM = "2026-12-01";
    private static final String TO = "2026-12-31";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void resetDeletesTheTrainingDataAndKeepsTheAccount() {
        TestAccounts.Session session = createAccount("reset-all@example.com");
        long revision = fillAccount(session);
        exchange(session, HttpMethod.POST, "/api/account/calendar-feed", null, CalendarFeedDto.class);

        assertThat(reset(session, "password").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        StateDto state = exchange(session, HttpMethod.GET, "/api/state", null, StateDto.class).getBody();
        assertThat(state.plan().days()).isEmpty();
        assertThat(state.plan().warmup()).isEmpty();
        assertThat(state.logs()).isEmpty();
        assertThat(state.revision()).isGreaterThan(revision);
        assertThat(sessions(session)).isEmpty();
        assertThat(types(session)).noneMatch(SessionTypeDto::custom);
        assertThat(kinds(session)).noneMatch(BlockKindDto::custom);

        // The account stays as it was: signed in, with its feed link.
        assertThat(TestAccounts.refresh(restTemplate, session).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(session, HttpMethod.GET, "/api/account/calendar-feed", null, CalendarFeedDto.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void anotherDeviceSavingItsOldPlanIsToldToReadTheEmptyOneFirst() {
        TestAccounts.Session session = createAccount("reset-stale@example.com");
        long revision = fillAccount(session);

        reset(session, "password");

        StateDto stale = new StateDto(new PlanDto(List.of("Seilspringen"), List.of()), List.of(), revision);
        assertThat(exchange(session, HttpMethod.PUT, "/api/state", stale, String.class).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void wrongPasswordDeletesNothing() {
        TestAccounts.Session session = createAccount("reset-wrong@example.com");
        fillAccount(session);

        assertThat(reset(session, "not-the-password").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(exchange(session, HttpMethod.GET, "/api/state", null, StateDto.class).getBody()
                .plan().days()).hasSize(1);
        assertThat(sessions(session)).hasSize(1);
    }

    @Test
    void withoutTokenIsUnauthorized() {
        assertThat(restTemplate.postForEntity("/api/account/reset", Map.of("password", "password"), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    /**
     * A plan of an own activity and block kind, a logged workout, and a planned session.
     *
     * @return the state revision afterwards
     */
    private long fillAccount(TestAccounts.Session session) {
        UUID typeId = exchange(session, HttpMethod.POST, "/api/session-types",
                new CreateSessionTypeRequest("Bouldern", null, null), SessionTypeDto.class).getBody().id();
        UUID kindId = exchange(session, HttpMethod.POST, "/api/block-kinds",
                new BlockKindRequest("Plyo", "#aa00ff"), BlockKindDto.class).getBody().id();
        DayDto day = new DayDto("ok1", "OK", typeId, "Oberkörper",
                List.of(new BlockDto(null, kindId, "Block", List.of(), null)));
        SessionDto log = new SessionDto("2026-12-02", "ok1", Map.of(), List.of(true), null, null, null, null);
        StateRevisionDto saved = exchange(session, HttpMethod.PUT, "/api/state",
                new StateDto(new PlanDto(List.of("Seilspringen"), List.of(day)), List.of(log), null),
                StateRevisionDto.class).getBody();
        assertThat(exchange(session, HttpMethod.POST, "/api/planned-sessions",
                new CreatePlannedSessionRequest("2026-12-03", null, typeId, "ok1", null), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return saved.revision();
    }

    private TestAccounts.Session createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        return TestAccounts.login(restTemplate, email, "password");
    }

    private ResponseEntity<String> reset(TestAccounts.Session session, String password) {
        return exchange(session, HttpMethod.POST, "/api/account/reset", Map.of("password", password), String.class);
    }

    private List<PlannedSessionDto> sessions(TestAccounts.Session session) {
        return list(session, "/api/planned-sessions?from=" + FROM + "&to=" + TO,
                new ParameterizedTypeReference<>() { });
    }

    private List<SessionTypeDto> types(TestAccounts.Session session) {
        return list(session, "/api/session-types", new ParameterizedTypeReference<>() { });
    }

    private List<BlockKindDto> kinds(TestAccounts.Session session) {
        return list(session, "/api/block-kinds", new ParameterizedTypeReference<>() { });
    }

    private <T> List<T> list(TestAccounts.Session session, String path,
                             ParameterizedTypeReference<List<T>> type) {
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(session)), type).getBody();
    }

    private <T> ResponseEntity<T> exchange(TestAccounts.Session session, HttpMethod method, String path,
                                           Object body, Class<T> type) {
        return restTemplate.exchange(path, method, new HttpEntity<>(body, bearer(session)), type);
    }

    private static HttpHeaders bearer(TestAccounts.Session session) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return headers;
    }
}
