package com.training.tracking;

import com.training.tracking.domain.RefreshToken;
import com.training.tracking.domain.User;
import com.training.tracking.dto.StateDto;
import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.repository.RefreshTokenRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs against a real embedded server (not MockMvc) so that container-level behavior — like
 * Boot's internal forward to /error when a controller throws ResponseStatusException — is
 * actually exercised through the Spring Security filter chain, the same as in production.
 */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JwtService jwtService;

    @Test
    void loginAndAccessOwnState() {
        String email = "user1@example.com";
        TestAccounts.create(userRepository, passwordEncoder, email, "correct-password");

        // Wrong password is rejected with a generic message.
        ResponseEntity<String> badLoginRes = restTemplate.postForEntity(
                "/api/auth/login", new LoginRequest(email, "wrong-password"), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, badLoginRes.getStatusCode());

        // Correct login succeeds.
        ResponseEntity<AuthResponse> loginRes = restTemplate.postForEntity(
                "/api/auth/login", new LoginRequest(email, "correct-password"), AuthResponse.class);
        assertEquals(HttpStatus.OK, loginRes.getStatusCode());
        String accessToken = loginRes.getBody().accessToken();
        assertTrue(!accessToken.isBlank());

        // /api/state requires a token.
        ResponseEntity<String> noAuthRes = restTemplate.getForEntity("/api/state", String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, noAuthRes.getStatusCode());

        // With a valid token, a brand-new user sees an empty plan rather than a null one, so the
        // client never has to tell "no account data" apart from "account with nothing in it".
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        ResponseEntity<StateDto> stateRes = restTemplate.exchange(
                "/api/state", HttpMethod.GET, new HttpEntity<>(headers), StateDto.class);
        assertEquals(HttpStatus.OK, stateRes.getStatusCode());
        assertTrue(stateRes.getBody().plan().days().isEmpty());
        assertTrue(stateRes.getBody().plan().warmup().isEmpty());
        assertTrue(stateRes.getBody().logs().isEmpty());
    }

    // A raw map, not the request record: its constructor normalises the address on this side
    // already, and the point is what the server does with it as a phone sends it.
    @Test
    void emailCasingAndSurroundingWhitespaceDoNotMatter() {
        TestAccounts.create(userRepository, passwordEncoder, "casing@example.com", "correct-password");

        ResponseEntity<String> loginRes = restTemplate.postForEntity("/api/auth/login",
                Map.of("email", "  Casing@EXAMPLE.com ", "password", "correct-password"), String.class);
        assertEquals(HttpStatus.OK, loginRes.getStatusCode());
    }

    @Test
    void accountStoredWithCapitalsBeforeNormalisationCanStillLogIn() {
        User legacy = new User();
        legacy.setEmail("Legacy@Example.com");
        legacy.setPasswordHash(passwordEncoder.encode("correct-password"));
        legacy.setCreatedAt(Instant.now());
        userRepository.save(legacy);

        ResponseEntity<String> loginRes = restTemplate.postForEntity("/api/auth/login",
                Map.of("email", "legacy@example.com", "password", "correct-password"), String.class);
        assertEquals(HttpStatus.OK, loginRes.getStatusCode());
    }

    @Test
    void refreshTokenTravelsOnlyAsAStrictHttpOnlyCookie() {
        TestAccounts.create(userRepository, passwordEncoder, "cookie@example.com", "correct-password");
        ResponseEntity<String> res = restTemplate.postForEntity("/api/auth/login",
                new LoginRequest("cookie@example.com", "correct-password"), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertFalse(res.getBody().contains("refreshToken"), "token stays out of the body");
        String setCookie = res.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertTrue(setCookie.startsWith("refreshToken="), setCookie);
        for (String attribute : List.of("Path=/api/auth", "Secure", "HttpOnly", "SameSite=Strict")) {
            assertTrue(setCookie.contains("; " + attribute), setCookie);
        }
    }

    @Test
    void refreshRotatesTheCookie() {
        TestAccounts.create(userRepository, passwordEncoder, "rotate@example.com", "correct-password");
        TestAccounts.Session session = TestAccounts.login(restTemplate, "rotate@example.com", "correct-password");

        ResponseEntity<String> refreshed = TestAccounts.refresh(restTemplate, session);
        assertEquals(HttpStatus.OK, refreshed.getStatusCode());
        String rotated = TestAccounts.refreshCookie(refreshed).getValue();
        assertNotEquals(session.refreshToken(), rotated);

        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, rotated, String.class).getStatusCode());
    }

    @Test
    void reusingARotatedTokenEndsThatSessionOnly() {
        TestAccounts.create(userRepository, passwordEncoder, "reuse@example.com", "correct-password");
        TestAccounts.Session phone = TestAccounts.login(restTemplate, "reuse@example.com", "correct-password");
        TestAccounts.Session laptop = TestAccounts.login(restTemplate, "reuse@example.com", "correct-password");
        String rotated = TestAccounts.refreshCookie(TestAccounts.refresh(restTemplate, phone)).getValue();

        // A copy of the old token comes back: refused, and the newer token of that login dies with it.
        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, phone).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, rotated, String.class).getStatusCode());

        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, laptop).getStatusCode());
    }

    @Test
    void aLoggedOutTokenComingBackIsNotTreatedAsReuse() {
        TestAccounts.create(userRepository, passwordEncoder, "stale@example.com", "correct-password");
        TestAccounts.Session session = TestAccounts.login(restTemplate, "stale@example.com", "correct-password");
        TestAccounts.Session other = TestAccounts.login(restTemplate, "stale@example.com", "correct-password");
        restTemplate.exchange("/api/auth/logout", HttpMethod.POST,
                new HttpEntity<>(TestAccounts.withRefreshCookie(session.refreshToken())), Void.class);

        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, session).getStatusCode());
        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, other).getStatusCode());
    }

    @Test
    void refreshNeverExtendsASessionPastItsMaximumLifetime() {
        TestAccounts.create(userRepository, passwordEncoder, "capped@example.com", "correct-password");
        TestAccounts.Session session = TestAccounts.login(restTemplate, "capped@example.com", "correct-password");
        // Truncated so the comparison below doesn't hinge on the database's timestamp precision.
        Instant startedAt = Instant.now().minus(Duration.ofDays(89)).truncatedTo(ChronoUnit.SECONDS);
        RefreshToken stored = storedToken(session.refreshToken());
        stored.setFamilyStartedAt(startedAt);
        refreshTokenRepository.save(stored);

        String rotated = TestAccounts.refreshCookie(TestAccounts.refresh(restTemplate, session)).getValue();

        RefreshToken next = storedToken(rotated);
        assertEquals(startedAt, next.getFamilyStartedAt());
        assertEquals(startedAt.plus(Duration.ofDays(90)), next.getExpiresAt());
    }

    // The server can't tell a duplicate request from a stolen copy, so the losers end the session the
    // winner continued. Tabs of one browser never race like this: authClient.refresh takes turns.
    @Test
    void parallelRefreshesWithOneTokenRotateItOnce() throws Exception {
        TestAccounts.create(userRepository, passwordEncoder, "race@example.com", "correct-password");
        TestAccounts.Session session = TestAccounts.login(restTemplate, "race@example.com", "correct-password");

        int attempts = 4;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        List<ResponseEntity<String>> responses = new ArrayList<>();
        try {
            List<Future<ResponseEntity<String>>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return TestAccounts.refresh(restTemplate, session);
                }));
            }
            start.countDown();
            for (Future<ResponseEntity<String>> result : results) {
                responses.add(result.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        List<HttpStatusCode> statuses = responses.stream().map(ResponseEntity::getStatusCode).toList();
        assertEquals(1, statuses.stream().filter(HttpStatus.OK::equals).count(), statuses.toString());
        assertEquals(attempts - 1, statuses.stream().filter(HttpStatus.UNAUTHORIZED::equals).count(),
                statuses.toString());

        String winner = responses.stream().filter(res -> res.getStatusCode() == HttpStatus.OK)
                .map(res -> TestAccounts.refreshCookie(res).getValue()).findFirst().orElseThrow();
        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, winner, String.class).getStatusCode());
    }

    @Test
    void refreshWithoutTheCookieIsRefused() {
        ResponseEntity<String> res = restTemplate.postForEntity("/api/auth/refresh", null, String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
    }

    @Test
    void logoutEndsTheSessionAndClearsTheCookie() {
        TestAccounts.create(userRepository, passwordEncoder, "leave@example.com", "correct-password");
        TestAccounts.Session session = TestAccounts.login(restTemplate, "leave@example.com", "correct-password");

        ResponseEntity<Void> res = restTemplate.exchange("/api/auth/logout", HttpMethod.POST,
                new HttpEntity<>(TestAccounts.withRefreshCookie(session.refreshToken())), Void.class);
        assertEquals(HttpStatus.NO_CONTENT, res.getStatusCode());
        assertTrue(res.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));

        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, session).getStatusCode());
    }

    @Test
    void logoutAllEndsEverySessionOfTheCallerOnly() {
        TestAccounts.create(userRepository, passwordEncoder, "everywhere@example.com", "correct-password");
        TestAccounts.create(userRepository, passwordEncoder, "bystander@example.com", "correct-password");
        TestAccounts.Session phone = TestAccounts.login(restTemplate, "everywhere@example.com", "correct-password");
        TestAccounts.Session laptop = TestAccounts.login(restTemplate, "everywhere@example.com", "correct-password");
        TestAccounts.Session bystander = TestAccounts.login(restTemplate, "bystander@example.com", "correct-password");

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(phone.accessToken());
        ResponseEntity<Void> res = restTemplate.exchange(
                "/api/account/logout-all", HttpMethod.POST, new HttpEntity<>(headers), Void.class);
        assertEquals(HttpStatus.NO_CONTENT, res.getStatusCode());

        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, phone).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, laptop).getStatusCode());
        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, bystander).getStatusCode());

        // The account itself is fine: logging in again starts a new session.
        TestAccounts.login(restTemplate, "everywhere@example.com", "correct-password");
    }

    @Test
    void logoutAllNeedsAToken() {
        ResponseEntity<String> res = restTemplate.postForEntity("/api/account/logout-all", null, String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
    }

    @Test
    void publicRegistrationIsGone() {
        ResponseEntity<String> res = restTemplate.postForEntity("/api/auth/register",
                Map.of("email", "walk-in@example.com", "password", "correct-password"), String.class);
        assertEquals(HttpStatus.NOT_FOUND, res.getStatusCode());
        assertTrue(userRepository.findByNormalizedEmail("walk-in@example.com").isEmpty());
    }

    private RefreshToken storedToken(String rawRefreshToken) {
        return refreshTokenRepository.findByTokenHash(jwtService.hashToken(rawRefreshToken)).orElseThrow();
    }
}
