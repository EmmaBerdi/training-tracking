package com.training.tracking.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-test-secret";

    private final JwtService jwtService = new JwtService(SECRET, "PT15M", "P30D", "P90D");

    @Test
    void accessTokenRoundTripsUserIdEmailAndSession() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        String token = jwtService.generateAccessToken(userId, "user@example.com", sessionId);

        var claims = jwtService.parseAccessToken(token).orElseThrow();

        assertEquals(userId, claims.userExternalId());
        assertEquals("user@example.com", claims.email());
        assertEquals(sessionId, claims.sessionId());
    }

    @Test
    void tokenFromBeforeSessionIdsStillAuthenticatesWithoutOne() {
        UUID userId = UUID.randomUUID();
        String token = Jwts.builder()
                .subject(userId.toString())
                .claim("email", "user@example.com")
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(15))))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        var claims = jwtService.parseAccessToken(token).orElseThrow();

        assertEquals(userId, claims.userExternalId());
        assertNull(claims.sessionId());
    }

    @Test
    void garbageTokenDoesNotAuthenticate() {
        assertTrue(jwtService.parseAccessToken("not-a-jwt").isEmpty());
    }

    @Test
    void tokenNamingTheUserByTheirInternalIdDoesNotAuthenticate() {
        String token = Jwts.builder()
                .subject("42")
                .claim("email", "user@example.com")
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(15))))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertTrue(jwtService.parseAccessToken(token).isEmpty());
    }

    @Test
    void tokenSignedWithDifferentSecretIsRejected() {
        JwtService other = new JwtService("different-secret-different-secret-different", "PT15M", "P30D", "P90D");
        String token = other.generateAccessToken(UUID.randomUUID(), "a@b.com", UUID.randomUUID());

        assertTrue(jwtService.parseAccessToken(token).isEmpty());
    }

    @Test
    void opaqueRefreshTokensAreUniqueAndHashDeterministically() {
        String a = jwtService.generateOpaqueRefreshToken();
        String b = jwtService.generateOpaqueRefreshToken();

        assertNotEquals(a, b);
        assertEquals(jwtService.hashToken(a), jwtService.hashToken(a));
        assertNotEquals(jwtService.hashToken(a), jwtService.hashToken(b));
    }

    @Test
    void refreshTokenOfAFreshLoginGetsTheFullTtl() {
        Instant before = Instant.now();

        Instant expiry = jwtService.refreshTokenExpiry(before);

        assertFalse(expiry.isBefore(before.plus(Duration.ofDays(30))));
        assertTrue(expiry.isBefore(before.plus(Duration.ofDays(31))));
    }

    @Test
    void refreshTokenNeverOutlivesItsFamily() {
        Instant familyStartedAt = Instant.now().minus(Duration.ofDays(80));

        assertEquals(familyStartedAt.plus(Duration.ofDays(90)), jwtService.refreshTokenExpiry(familyStartedAt));
    }
}
