package com.training.tracking;

import com.training.tracking.domain.User;
import com.training.tracking.dto.CreatePlannedSessionRequest;
import com.training.tracking.dto.CreateSessionTypeRequest;
import com.training.tracking.dto.PlannedSessionDto;
import com.training.tracking.dto.SessionTypeDto;
import com.training.tracking.dto.UpdatePlannedSessionRequest;
import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.repository.UserRepository;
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

import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Only external ids leave the backend, and someone else's answers like one that doesn't exist. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class ExternalIdFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void theLoginAndItsTokenNameTheAccountByItsExternalId() {
        User user = TestAccounts.create(userRepository, passwordEncoder, "external-login@example.com", "password");

        AuthResponse auth = restTemplate.postForEntity("/api/auth/login",
                new LoginRequest("external-login@example.com", "password"), AuthResponse.class).getBody();

        assertThat(auth.userId()).isEqualTo(user.getExternalId());
        String payload = new String(Base64.getUrlDecoder().decode(auth.accessToken().split("\\.")[1]));
        assertThat(payload).contains("\"sub\":\"" + user.getExternalId() + "\"");
    }

    @Test
    void anotherAccountsSessionAnswersLikeAMissingOne() {
        HttpHeaders owner = bearer("external-owner@example.com");
        HttpHeaders stranger = bearer("external-stranger@example.com");
        UUID typeId = send(owner, HttpMethod.POST, "/api/session-types",
                new CreateSessionTypeRequest("Rudern", null, null), SessionTypeDto.class).getBody().id();
        UUID sessionId = send(owner, HttpMethod.POST, "/api/planned-sessions",
                new CreatePlannedSessionRequest("2026-08-03", null, typeId, null, null), PlannedSessionDto.class)
                .getBody().id();
        UpdatePlannedSessionRequest update = new UpdatePlannedSessionRequest(typeId, null, "fremd", null, null);

        assertThat(send(stranger, HttpMethod.PUT, "/api/planned-sessions/" + sessionId, update, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(stranger, HttpMethod.PUT, "/api/planned-sessions/" + UUID.randomUUID(), update, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(owner, HttpMethod.PUT, "/api/planned-sessions/" + sessionId, update, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aNumericIdIsNoLongerAddressable() {
        HttpHeaders owner = bearer("external-numeric@example.com");

        assertThat(send(owner, HttpMethod.DELETE, "/api/session-types/1", null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private HttpHeaders bearer(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(TestAccounts.login(restTemplate, email, "password").accessToken());
        return headers;
    }

    private <T> ResponseEntity<T> send(HttpHeaders headers, HttpMethod method, String path, Object body, Class<T> type) {
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), type);
    }
}
