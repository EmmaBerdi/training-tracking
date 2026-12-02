package com.training.tracking;

import com.training.tracking.domain.User;
import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.web.RefreshCookie;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.HttpCookie;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Active accounts for tests, stored directly: the app itself only creates them by invitation. */
final class TestAccounts {

    /** A signed-in client: the bearer token from the body, the refresh token from the cookie. */
    record Session(String accessToken, String refreshToken) {
    }

    private TestAccounts() {
    }

    static User create(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       String email, String password) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setCreatedAt(Instant.now());
        return userRepository.save(user);
    }

    static Session login(TestRestTemplate restTemplate, String email, String password) {
        ResponseEntity<AuthResponse> res = restTemplate.postForEntity("/api/auth/login",
                new LoginRequest(email, password), AuthResponse.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return session(res);
    }

    static Session session(ResponseEntity<AuthResponse> res) {
        return new Session(res.getBody().accessToken(), refreshCookie(res).getValue());
    }

    /** The refresh cookie a response sets; fails the test when there is none. */
    static HttpCookie refreshCookie(ResponseEntity<?> res) {
        return res.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE).stream()
                .map(HttpCookie::parse)
                .flatMap(List::stream)
                .filter(cookie -> cookie.getName().equals(RefreshCookie.NAME))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no refresh cookie in " + res.getHeaders()));
    }

    static ResponseEntity<String> refresh(TestRestTemplate restTemplate, Session session) {
        return refresh(restTemplate, session.refreshToken(), String.class);
    }

    static <T> ResponseEntity<T> refresh(TestRestTemplate restTemplate, String refreshToken, Class<T> type) {
        return restTemplate.exchange("/api/auth/refresh", HttpMethod.POST,
                new HttpEntity<>(withRefreshCookie(refreshToken)), type);
    }

    static HttpHeaders withRefreshCookie(String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, RefreshCookie.NAME + "=" + refreshToken);
        return headers;
    }
}
