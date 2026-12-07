package com.training.tracking.service;

import com.training.tracking.domain.RefreshToken;
import com.training.tracking.domain.User;
import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.repository.RefreshTokenRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    /** Encoded by the real encoder so it carries the same bcrypt cost as stored hashes. */
    private final String dummyHash;

    public AuthService(UserRepository userRepository,
                        RefreshTokenRepository refreshTokenRepository,
                        PasswordEncoder passwordEncoder,
                        JwtService jwtService) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public AuthSession login(LoginRequest request) {
        // The same answer, after the same single bcrypt check, for an unknown address, an invited
        // account (no hash yet), a deactivated one and a wrong password, so neither the response
        // nor its timing reveals whether or in which state the account exists.
        User user = userRepository.findByNormalizedEmail(request.email()).orElse(null);
        boolean hasPassword = user != null && user.getPasswordHash() != null;
        boolean passwordMatches = passwordEncoder.matches(request.password(),
                hasPassword ? user.getPasswordHash() : dummyHash);
        if (!hasPassword || !passwordMatches || !user.isActive()) {
            throw invalidCredentials();
        }
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);
        return issueTokens(user);
    }

    /**
     * {@code rawRefreshToken} is null when the request came without the cookie. A token that was
     * already rotated has been copied — the client got a newer one, and tabs of one browser take
     * turns (authClient.refresh) — so it revokes its family, ending the session on whichever side
     * holds the newer token. No rollback for the 401, or that revocation would be undone with it.
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthSession refresh(String rawRefreshToken) {
        if (rawRefreshToken == null) {
            throw invalidRefreshToken();
        }
        String hash = jwtService.hashToken(rawRefreshToken);
        if (refreshTokenRepository.rotate(hash, Instant.now()) == 0) {
            refreshTokenRepository.findByTokenHash(hash)
                    .filter(stored -> stored.getRotatedAt() != null)
                    .ifPresent(this::revokeReusedFamily);
            throw invalidRefreshToken();
        }
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(AuthService::invalidRefreshToken);
        if (!stored.getUser().isActive()) {
            throw invalidRefreshToken();
        }
        return issueTokens(stored.getUser(), stored.getFamilyId(), stored.getFamilyStartedAt());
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

    /** Starts a new session for an account that just proved itself: login, accepted invitation. */
    AuthSession issueTokens(User user) {
        return issueTokens(user, UUID.randomUUID(), Instant.now());
    }

    private AuthSession issueTokens(User user, UUID familyId, Instant familyStartedAt) {
        String accessToken = jwtService.generateAccessToken(user.getExternalId(), user.getEmail());
        String rawRefreshToken = jwtService.generateOpaqueRefreshToken();

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setFamilyId(familyId);
        refreshToken.setFamilyStartedAt(familyStartedAt);
        refreshToken.setTokenHash(jwtService.hashToken(rawRefreshToken));
        refreshToken.setExpiresAt(jwtService.refreshTokenExpiry(familyStartedAt));
        refreshToken.setRevoked(false);
        refreshToken.setCreatedAt(Instant.now());
        refreshTokenRepository.save(refreshToken);

        AuthResponse response = new AuthResponse(accessToken, jwtService.getAccessTokenTtlSeconds(),
                user.getEmail(), user.getDisplayName(), user.isAdmin(), user.getExternalId());
        return new AuthSession(response, rawRefreshToken);
    }

    private static ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid email or password");
    }

    private static ResponseStatusException invalidRefreshToken() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid or expired refresh token");
    }
}
