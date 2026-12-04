package com.training.tracking.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Access tokens are short-lived signed JWTs (stateless, no DB lookup to verify).
 * Refresh tokens are opaque random strings stored only as a hash, so they can be revoked on logout/rotation.
 */
@Service
public class JwtService {

    private final SecretKey signingKey;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;
    private final Duration maxSessionLifetime;
    private final SecureRandom random = new SecureRandom();

    public JwtService(@Value("${app.jwt.secret}") String secret,
                       @Value("${app.jwt.access-token-ttl}") String accessTokenTtl,
                       @Value("${app.jwt.refresh-token-ttl}") String refreshTokenTtl,
                       @Value("${app.jwt.max-session-lifetime}") String maxSessionLifetime) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtl = Duration.parse(accessTokenTtl);
        this.refreshTokenTtl = Duration.parse(refreshTokenTtl);
        this.maxSessionLifetime = Duration.parse(maxSessionLifetime);
    }

    /** What a valid access token says: whose it is, by the account's external id, and its email. */
    public record AccessToken(UUID userExternalId, String email) {
    }

    /** The subject is the external id: a JWT is only signed, so the client can read everything in it. */
    public String generateAccessToken(UUID userExternalId, String email) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userExternalId.toString())
                .claim("email", email)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTokenTtl)))
                .signWith(signingKey)
                .compact();
    }

    public long getAccessTokenTtlSeconds() {
        return accessTokenTtl.getSeconds();
    }

    /**
     * Returns the token's claims, or empty if the token is missing, malformed, or expired — or still
     * carries the numeric user id tokens had before external ids, which then simply reads as signed out.
     */
    public Optional<AccessToken> parseAccessToken(String token) {
        try {
            var jws = Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(token);
            UUID userExternalId = UUID.fromString(jws.getPayload().getSubject());
            String email = jws.getPayload().get("email", String.class);
            return Optional.of(new AccessToken(userExternalId, email));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public String generateOpaqueRefreshToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Each rotation slides the expiry forward, but never past the family's maximum lifetime, so a
     * session that keeps refreshing — a stolen copy included — still ends (RFC 9700 §4.14.2).
     */
    public Instant refreshTokenExpiry(Instant familyStartedAt) {
        Instant sliding = Instant.now().plus(refreshTokenTtl);
        Instant cap = familyStartedAt.plus(maxSessionLifetime);
        return sliding.isBefore(cap) ? sliding : cap;
    }

    public String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
