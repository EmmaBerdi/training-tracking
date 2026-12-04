package com.training.tracking.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * The refresh token's cookie. HttpOnly keeps it from scripts, so an XSS can't carry the 30-day
 * token off the device; SameSite=Strict keeps other sites from making the browser send it.
 */
@Component
public class RefreshCookie {

    public static final String NAME = "refreshToken";
    /** Only refresh, logout and accepting an invitation read it; other APIs go without it. */
    private static final String PATH = "/api/auth";

    private final boolean secure;
    private final Duration maxAge;

    public RefreshCookie(@Value("${app.auth.refresh-cookie-secure}") boolean secure,
                         @Value("${app.jwt.refresh-token-ttl}") String refreshTokenTtl) {
        this.secure = secure;
        this.maxAge = Duration.parse(refreshTokenTtl);
    }

    public String issue(String refreshToken) {
        return build(refreshToken, maxAge);
    }

    public String clear() {
        return build("", Duration.ZERO);
    }

    private String build(String value, Duration age) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path(PATH)
                .maxAge(age)
                .build()
                .toString();
    }
}
