package com.training.tracking;

import com.training.tracking.dto.auth.AccountSessionDto;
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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Listing and ending the account's sessions, through the real filter chain like AuthFlowTest. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountSessionsFlowTest {

    private static final String PHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Safari/604.1";
    private static final String LAPTOP = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Firefox/133.0";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void listsEachSignedInDeviceAndMarksTheCallersOwn() {
        createAccount("sessions-list@example.com");
        TestAccounts.Session phone = login("sessions-list@example.com", PHONE);
        TestAccounts.Session laptop = login("sessions-list@example.com", LAPTOP);

        List<AccountSessionDto> sessions = sessions(laptop);

        assertThat(sessions).extracting(AccountSessionDto::userAgent).containsExactly(LAPTOP, PHONE);
        assertThat(sessions).extracting(AccountSessionDto::current).containsExactly(true, false);
        assertThat(sessions).allSatisfy(session -> {
            assertThat(session.startedAt()).isNotNull();
            assertThat(session.lastActiveAt()).isNotNull();
        });
        assertThat(sessions(phone)).extracting(AccountSessionDto::current).containsExactly(false, true);
    }

    @Test
    void aRefreshKeepsTheSessionAndUpdatesItsBrowser() {
        createAccount("sessions-refresh@example.com");
        TestAccounts.Session session = login("sessions-refresh@example.com", PHONE);
        UUID id = sessions(session).getFirst().id();

        HttpHeaders headers = TestAccounts.withRefreshCookie(session.refreshToken());
        headers.set(HttpHeaders.USER_AGENT, "  " + LAPTOP + "  ");
        ResponseEntity<AuthResponse> refreshed = restTemplate.exchange("/api/auth/refresh", HttpMethod.POST,
                new HttpEntity<>(headers), AuthResponse.class);
        TestAccounts.Session next = TestAccounts.session(refreshed);

        List<AccountSessionDto> sessions = sessions(next);
        assertThat(sessions).hasSize(1);
        assertEquals(id, sessions.getFirst().id());
        assertEquals(LAPTOP, sessions.getFirst().userAgent());
        assertThat(sessions.getFirst().current()).isTrue();
    }

    @Test
    void overlongUserAgentIsCutAndAMissingOneLeftEmpty() {
        createAccount("sessions-agent@example.com");
        TestAccounts.Session overlong = login("sessions-agent@example.com", "x".repeat(400));
        TestAccounts.Session blank = login("sessions-agent@example.com", " ");

        List<AccountSessionDto> sessions = sessions(overlong);

        assertThat(sessions).extracting(AccountSessionDto::userAgent).containsExactly(null, "x".repeat(256));
        assertThat(sessions(blank)).hasSize(2);
    }

    @Test
    void endingAnotherSessionSignsThatDeviceOutAtItsNextRefresh() {
        createAccount("sessions-revoke@example.com");
        TestAccounts.Session phone = login("sessions-revoke@example.com", PHONE);
        TestAccounts.Session laptop = login("sessions-revoke@example.com", LAPTOP);
        UUID phoneId = idOf(laptop, PHONE);

        assertEquals(HttpStatus.NO_CONTENT, revoke(laptop, phoneId).getStatusCode());

        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, phone).getStatusCode());
        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, laptop).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, revoke(laptop, phoneId).getStatusCode());
    }

    @Test
    void theCallersOwnSessionIsEndedByLoggingOutInstead() {
        createAccount("sessions-own@example.com");
        TestAccounts.Session session = login("sessions-own@example.com", PHONE);

        assertEquals(HttpStatus.CONFLICT, revoke(session, idOf(session, PHONE)).getStatusCode());
        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, session).getStatusCode());
    }

    @Test
    void anotherAccountsSessionCannotBeEndedOrSeen() {
        createAccount("sessions-victim@example.com");
        createAccount("sessions-intruder@example.com");
        TestAccounts.Session victim = login("sessions-victim@example.com", PHONE);
        TestAccounts.Session intruder = login("sessions-intruder@example.com", LAPTOP);
        UUID victimId = idOf(victim, PHONE);

        assertThat(sessions(intruder)).extracting(AccountSessionDto::id).doesNotContain(victimId);
        assertEquals(HttpStatus.NOT_FOUND, revoke(intruder, victimId).getStatusCode());
        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, victim).getStatusCode());
    }

    @Test
    void loggedOutSessionsAreNotListed() {
        createAccount("sessions-logout@example.com");
        TestAccounts.Session phone = login("sessions-logout@example.com", PHONE);
        TestAccounts.Session laptop = login("sessions-logout@example.com", LAPTOP);

        restTemplate.exchange("/api/auth/logout", HttpMethod.POST,
                new HttpEntity<>(TestAccounts.withRefreshCookie(phone.refreshToken())), Void.class);

        assertThat(sessions(laptop)).extracting(AccountSessionDto::userAgent).containsExactly(LAPTOP);
    }

    @Test
    void withoutTokenIsUnauthorized() {
        ResponseEntity<String> res = restTemplate.getForEntity("/api/account/sessions", String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
    }

    private void createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
    }

    private TestAccounts.Session login(String email, String userAgent) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.USER_AGENT, userAgent);
        ResponseEntity<AuthResponse> res = restTemplate.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(new LoginRequest(email, "password"), headers), AuthResponse.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return TestAccounts.session(res);
    }

    private List<AccountSessionDto> sessions(TestAccounts.Session session) {
        ResponseEntity<AccountSessionDto[]> res = restTemplate.exchange("/api/account/sessions", HttpMethod.GET,
                new HttpEntity<>(bearer(session)), AccountSessionDto[].class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return List.of(res.getBody());
    }

    private UUID idOf(TestAccounts.Session caller, String userAgent) {
        return sessions(caller).stream()
                .filter(session -> userAgent.equals(session.userAgent()))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private ResponseEntity<String> revoke(TestAccounts.Session session, UUID id) {
        return restTemplate.exchange("/api/account/sessions/" + id, HttpMethod.DELETE,
                new HttpEntity<>(bearer(session)), String.class);
    }

    private static HttpHeaders bearer(TestAccounts.Session session) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return headers;
    }
}
