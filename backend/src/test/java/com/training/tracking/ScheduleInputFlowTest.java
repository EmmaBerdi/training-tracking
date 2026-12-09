package com.training.tracking;

import com.training.tracking.dto.CreatePlannedSessionRequest;
import com.training.tracking.dto.CreateRecurringRuleRequest;
import com.training.tracking.dto.CreateSessionTypeRequest;
import com.training.tracking.dto.PlannedSessionDto;
import com.training.tracking.dto.SessionTypeDto;
import com.training.tracking.dto.UpdatePlannedSessionRequest;
import com.training.tracking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;

import static com.training.tracking.dto.CreatePlannedSessionRequest.MAX_NOTES;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the calendar endpoints refuse before it reaches a column too narrow for it, which would
 * otherwise answer 500 instead of saying what was wrong.
 */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ScheduleInputFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private HttpHeaders headers;

    @BeforeEach
    void logIn() {
        String email = "schedule-input-" + System.nanoTime() + "@example.com";
        TestAccounts.create(userRepository, passwordEncoder, email, "correct-password");
        headers = new HttpHeaders();
        headers.setBearerAuth(TestAccounts.login(restTemplate, email, "correct-password").accessToken());
    }

    @Test
    void aSessionTypeTakesAColourInputsValueAndAShortIcon() {
        assertThat(createType("Klettern", "#5b9bc9", "x".repeat(32)).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        assertThat(createType("Laufen", "red; background: url(x)", null).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createType("Rudern", "#5b9bc9aa", null).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(createType("Yoga", null, "x".repeat(33)).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void notesAreLimitedOnSessionsAndSeries() {
        UUID typeId = createType("Gym", null, null).getBody().id();
        String longest = "x".repeat(MAX_NOTES);
        String tooLong = longest + "x";

        ResponseEntity<PlannedSessionDto> created = send(HttpMethod.POST, "/api/planned-sessions",
                new CreatePlannedSessionRequest("2026-08-03", null, typeId, null, longest), PlannedSessionDto.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(send(HttpMethod.POST, "/api/planned-sessions",
                new CreatePlannedSessionRequest("2026-08-04", null, typeId, null, tooLong), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(send(HttpMethod.PUT, "/api/planned-sessions/" + created.getBody().id(),
                new UpdatePlannedSessionRequest(typeId, null, tooLong, null, null), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(send(HttpMethod.POST, "/api/recurring-rules",
                new CreateRecurringRuleRequest(typeId, null, null, tooLong, "weekly", 1, null, null,
                        "2026-08-03", null, null, null), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private ResponseEntity<SessionTypeDto> createType(String label, String color, String icon) {
        return send(HttpMethod.POST, "/api/session-types", new CreateSessionTypeRequest(label, color, icon),
                SessionTypeDto.class);
    }

    private <T> ResponseEntity<T> send(HttpMethod method, String path, Object body, Class<T> type) {
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), type);
    }
}
