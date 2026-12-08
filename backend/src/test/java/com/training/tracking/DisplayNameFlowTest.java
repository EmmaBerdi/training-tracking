package com.training.tracking;

import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.ChangeDisplayNameResponse;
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

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Changing the account's own display name, through the real filter chain like AuthFlowTest. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DisplayNameFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void nameIsTrimmedStoredAndHandedOutOnTheNextRefresh() {
        TestAccounts.Session session = createAccount("name-set@example.com");

        ResponseEntity<ChangeDisplayNameResponse> res = put(session, Map.of("displayName", "  Emma  "),
                ChangeDisplayNameResponse.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals("Emma", res.getBody().displayName());

        ResponseEntity<AuthResponse> refreshed =
                TestAccounts.refresh(restTemplate, session.refreshToken(), AuthResponse.class);
        assertEquals("Emma", refreshed.getBody().displayName());
    }

    @Test
    void blankOrMissingNameRemovesIt() {
        TestAccounts.Session session = createAccount("name-clear@example.com");
        put(session, Map.of("displayName", "Emma"), ChangeDisplayNameResponse.class);

        ResponseEntity<ChangeDisplayNameResponse> blank = put(session, Map.of("displayName", "   "),
                ChangeDisplayNameResponse.class);
        assertEquals(HttpStatus.OK, blank.getStatusCode());
        assertNull(blank.getBody().displayName());

        put(session, Map.of("displayName", "Emma"), ChangeDisplayNameResponse.class);
        ResponseEntity<ChangeDisplayNameResponse> missing = put(session, Collections.emptyMap(),
                ChangeDisplayNameResponse.class);
        assertNull(missing.getBody().displayName());
        assertNull(userRepository.findByNormalizedEmail("name-clear@example.com").orElseThrow().getDisplayName());
    }

    @Test
    void overlongNameIsRejectedAndKeepsTheOldOne() {
        TestAccounts.Session session = createAccount("name-long@example.com");
        put(session, Map.of("displayName", "Emma"), ChangeDisplayNameResponse.class);

        ResponseEntity<String> res = put(session, Map.of("displayName", "x".repeat(256)), String.class);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertEquals("Emma", userRepository.findByNormalizedEmail("name-long@example.com").orElseThrow().getDisplayName());
    }

    @Test
    void withoutTokenIsUnauthorized() {
        ResponseEntity<String> res = restTemplate.exchange("/api/account/display-name", HttpMethod.PUT,
                new HttpEntity<>(Map.of("displayName", "Emma")), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
    }

    private TestAccounts.Session createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        return TestAccounts.login(restTemplate, email, "password");
    }

    private <T> ResponseEntity<T> put(TestAccounts.Session session, Object body, Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return restTemplate.exchange("/api/account/display-name", HttpMethod.PUT,
                new HttpEntity<>(body, headers), type);
    }
}
