package com.training.tracking.service;

import com.training.tracking.domain.RefreshToken;
import com.training.tracking.domain.User;
import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.observability.LabeledCounter;
import com.training.tracking.observability.Outcomes;
import com.training.tracking.repository.RefreshTokenRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    static final String LOGIN_METRIC = "auth.login";
    static final String REFRESH_METRIC = "auth.refresh";
    static final String INVALID_CREDENTIALS = "invalid_credentials";
    static final String INACTIVE_ACCOUNT = "inactive_account";
    /** Unknown, expired, revoked or missing. */
    static final String INVALID_TOKEN = "invalid_token";
    static final String REUSE_DETECTED = "reuse_detected";
    /** The width of refresh_token.user_agent. */
    static final int USER_AGENT_MAX_LENGTH = 256;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    /** Encoded by the real encoder so it carries the same bcrypt cost as stored hashes. */
    private final String dummyHash;
    private final LabeledCounter logins;
    private final LabeledCounter refreshes;

    public AuthService(UserRepository userRepository,
                        RefreshTokenRepository refreshTokenRepository,
                        PasswordEncoder passwordEncoder,
                        JwtService jwtService,
                        MeterRegistry meterRegistry) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
        this.logins = new LabeledCounter(meterRegistry, LOGIN_METRIC,
                "Login attempts that reached the password check, by outcome", "{attempt}",
                Outcomes.LABEL, List.of(Outcomes.SUCCESS, INVALID_CREDENTIALS, INACTIVE_ACCOUNT));
        this.refreshes = new LabeledCounter(meterRegistry, REFRESH_METRIC,
                "Refresh-token exchanges, by outcome", "{attempt}",
                Outcomes.LABEL, List.of(Outcomes.SUCCESS, INVALID_TOKEN, REUSE_DETECTED, INACTIVE_ACCOUNT));
    }

    /** {@code userAgent} is the request's User-Agent header, null when it had none. */
    @Transactional
    public AuthSession login(LoginRequest request, String userAgent) {
        // The same answer, after the same single bcrypt check, for an unknown address, an invited
        // account (no hash yet), a deactivated one and a wrong password, so neither the response
        // nor its timing reveals whether or in which state the account exists.
        User user = userRepository.findByNormalizedEmail(request.email()).orElse(null);
        boolean hasPassword = user != null && user.getPasswordHash() != null;
        boolean passwordMatches = passwordEncoder.matches(request.password(),
                hasPassword ? user.getPasswordHash() : dummyHash);
        if (!hasPassword || !passwordMatches) {
            throw rejectedLogin(INVALID_CREDENTIALS);
        }
        // Told apart for the metric only: the caller gets the same answer at the same cost.
        if (!user.isActive()) {
            throw rejectedLogin(INACTIVE_ACCOUNT);
        }
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);
        AuthSession session = issueTokens(user, userAgent);
        logins.increment(Outcomes.SUCCESS);
        return session;
    }

    /**
     * {@code rawRefreshToken} is null when the request came without the cookie. A token that was
     * already rotated has been copied — the client got a newer one, and tabs of one browser take
     * turns (authClient.refresh) — so it revokes its family, ending the session on whichever side
     * holds the newer token. No rollback for the 401, or that revocation would be undone with it.
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthSession refresh(String rawRefreshToken, String userAgent) {
        if (rawRefreshToken == null) {
            throw rejectedRefresh(INVALID_TOKEN);
        }
        String hash = jwtService.hashToken(rawRefreshToken);
        if (refreshTokenRepository.rotate(hash, Instant.now()) == 0) {
            Optional<RefreshToken> reused = refreshTokenRepository.findByTokenHash(hash)
                    .filter(stored -> stored.getRotatedAt() != null);
            reused.ifPresent(this::revokeReusedFamily);
            throw rejectedRefresh(reused.isPresent() ? REUSE_DETECTED : INVALID_TOKEN);
        }
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> rejectedRefresh(INVALID_TOKEN));
        if (!stored.getUser().isActive()) {
            throw rejectedRefresh(INACTIVE_ACCOUNT);
        }
        AuthSession session = issueTokens(stored.getUser(), stored.getFamilyId(), stored.getFamilyStartedAt(),
                userAgent);
        refreshes.increment(Outcomes.SUCCESS);
        return session;
    }

    private void revokeReusedFamily(RefreshToken reused) {
        log.warn("Rotated refresh token reused for user {}; revoking token family {}",
                reused.getUser().getExternalId(), reused.getFamilyId());
        refreshTokenRepository.revokeFamily(reused.getFamilyId());
    }

    /** {@code rawRefreshToken} is null when the request came without the cookie. */
    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null) {
            return;
        }
        String hash = jwtService.hashToken(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(hash).ifPresent(stored -> {
            stored.setRevoked(true);
            refreshTokenRepository.save(stored);
        });
    }

    /**
     * Ends every session of the account, the calling device's included, at its next refresh; an
     * access token already handed out stays valid until it expires (app.jwt.access-token-ttl).
     */
    @Transactional
    public void logoutAll(Long userId) {
        refreshTokenRepository.revokeAllForUser(userId);
    }

    /**
     * Starts a new session for an account that just proved itself: login, accepted invitation,
     * restored account.
     */
    AuthSession issueTokens(User user, String userAgent) {
        return issueTokens(user, UUID.randomUUID(), Instant.now(), userAgent);
    }

    private AuthSession issueTokens(User user, UUID familyId, Instant familyStartedAt, String userAgent) {
        String accessToken = jwtService.generateAccessToken(user.getExternalId(), user.getEmail(), familyId);
        String rawRefreshToken = jwtService.generateOpaqueRefreshToken();

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setFamilyId(familyId);
        refreshToken.setFamilyStartedAt(familyStartedAt);
        refreshToken.setTokenHash(jwtService.hashToken(rawRefreshToken));
        refreshToken.setExpiresAt(jwtService.refreshTokenExpiry(familyStartedAt));
        refreshToken.setRevoked(false);
        refreshToken.setCreatedAt(Instant.now());
        refreshToken.setUserAgent(displayUserAgent(userAgent));
        refreshTokenRepository.save(refreshToken);

        AuthResponse response = new AuthResponse(accessToken, jwtService.getAccessTokenTtlSeconds(),
                user.getEmail(), user.getDisplayName(), user.isAdmin(), user.getExternalId());
        return new AuthSession(response, rawRefreshToken);
    }

    /** Only ever shown, so a blank one is dropped and an overlong one cut rather than refused. */
    static String displayUserAgent(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        String trimmed = userAgent.strip();
        return trimmed.length() > USER_AGENT_MAX_LENGTH ? trimmed.substring(0, USER_AGENT_MAX_LENGTH) : trimmed;
    }

    private ResponseStatusException rejectedLogin(String outcome) {
        logins.increment(outcome);
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid email or password");
    }

    private ResponseStatusException rejectedRefresh(String outcome) {
        refreshes.increment(outcome);
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid or expired refresh token");
    }
}
