package com.training.tracking.service;

import com.training.tracking.domain.RefreshToken;
import com.training.tracking.domain.User;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.observability.Outcomes;
import com.training.tracking.repository.RefreshTokenRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.search.Search;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Every failed login must cost one bcrypt check, or its timing tells which addresses have accounts.
 * The metrics may tell an inactive account apart; the answer may not.
 */
class AuthServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final RefreshTokenRepository refreshTokenRepository = mock(RefreshTokenRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final JwtService jwtService = mock(JwtService.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final AuthService service;

    AuthServiceTest() {
        when(passwordEncoder.encode(anyString())).thenReturn("dummy-hash");
        when(jwtService.hashToken("raw-token")).thenReturn("token-hash");
        service = new AuthService(userRepository, refreshTokenRepository, passwordEncoder, jwtService,
                meterRegistry);
    }

    @Test
    void everyOutcomeHasASeriesFromTheStart() {
        assertThat(meterRegistry.find(AuthService.LOGIN_METRIC).counters())
                .extracting(counter -> counter.getId().getTag(Outcomes.LABEL))
                .containsExactlyInAnyOrder("success", "invalid_credentials", "inactive_account");
        assertThat(meterRegistry.find(AuthService.REFRESH_METRIC).counters())
                .extracting(counter -> counter.getId().getTag(Outcomes.LABEL))
                .containsExactlyInAnyOrder("success", "invalid_token", "reuse_detected", "inactive_account");
        assertThat(meterRegistry.getMeters()).allSatisfy(meter -> {
            assertThat(meter.getId().getTags()).hasSize(1);
            assertThat(meter.getId().getDescription()).isNotBlank();
            assertThat(meter.getId().getBaseUnit()).isNotBlank();
        });
    }

    @Test
    void unknownAddressStillChecksAPassword() {
        when(userRepository.findByNormalizedEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertRejected(new LoginRequest("nobody@example.com", "secret"));
        verify(passwordEncoder, times(1)).matches("secret", "dummy-hash");
        assertOnlyLogin(AuthService.INVALID_CREDENTIALS);
    }

    @Test
    void invitedAccountStillChecksAPassword() {
        User user = user(User.STATUS_INVITED, null);
        when(userRepository.findByNormalizedEmail("user@example.com")).thenReturn(Optional.of(user));

        assertRejected(new LoginRequest("user@example.com", "secret"));
        verify(passwordEncoder, times(1)).matches("secret", "dummy-hash");
        assertOnlyLogin(AuthService.INVALID_CREDENTIALS);
    }

    @Test
    void deactivatedAccountIsRejectedEvenWithTheRightPassword() {
        User user = user(User.STATUS_DEACTIVATED, "real-hash");
        when(userRepository.findByNormalizedEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret", "real-hash")).thenReturn(true);

        assertRejected(new LoginRequest("user@example.com", "secret"));
        verify(passwordEncoder, times(1)).matches(anyString(), anyString());
        assertOnlyLogin(AuthService.INACTIVE_ACCOUNT);
    }

    @Test
    void deactivatedAccountWithAWrongPasswordIsJustInvalidCredentials() {
        User user = user(User.STATUS_DEACTIVATED, "real-hash");
        when(userRepository.findByNormalizedEmail("user@example.com")).thenReturn(Optional.of(user));

        assertRejected(new LoginRequest("user@example.com", "wrong"));
        assertOnlyLogin(AuthService.INVALID_CREDENTIALS);
    }

    @Test
    void wrongPasswordIsRejected() {
        User user = user(User.STATUS_ACTIVE, "real-hash");
        when(userRepository.findByNormalizedEmail("user@example.com")).thenReturn(Optional.of(user));

        assertRejected(new LoginRequest("user@example.com", "wrong"));
        verify(passwordEncoder, times(1)).matches("wrong", "real-hash");
        assertOnlyLogin(AuthService.INVALID_CREDENTIALS);
    }

    @Test
    void rightPasswordLogsIn() {
        User user = user(User.STATUS_ACTIVE, "real-hash");
        when(userRepository.findByNormalizedEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret", "real-hash")).thenReturn(true);

        AuthSession session = service.login(new LoginRequest("user@example.com", "secret"), null);

        assertThat(session.response().email()).isEqualTo("user@example.com");
        assertThat(user.getLastLoginAt()).isNotNull();
        assertOnlyLogin(Outcomes.SUCCESS);
    }

    @Test
    void refreshWithoutACookieIsInvalid() {
        assertRefreshRejected(null);
        assertOnlyRefresh(AuthService.INVALID_TOKEN);
    }

    @Test
    void refreshWithAnUnknownOrExpiredTokenIsInvalid() {
        when(refreshTokenRepository.findByTokenHash("token-hash")).thenReturn(Optional.empty());

        assertRefreshRejected("raw-token");
        assertOnlyRefresh(AuthService.INVALID_TOKEN);
    }

    @Test
    void refreshWithAnAlreadyRotatedTokenIsReuse() {
        RefreshToken rotated = token(user(User.STATUS_ACTIVE, "real-hash"));
        rotated.setRotatedAt(Instant.now());
        when(refreshTokenRepository.findByTokenHash("token-hash")).thenReturn(Optional.of(rotated));

        assertRefreshRejected("raw-token");
        verify(refreshTokenRepository).revokeFamily(rotated.getFamilyId());
        assertOnlyRefresh(AuthService.REUSE_DETECTED);
    }

    @Test
    void refreshForADeactivatedAccountIsInactive() {
        when(refreshTokenRepository.rotate(any(), any())).thenReturn(1);
        when(refreshTokenRepository.findByTokenHash("token-hash"))
                .thenReturn(Optional.of(token(user(User.STATUS_DEACTIVATED, "real-hash"))));

        assertRefreshRejected("raw-token");
        assertOnlyRefresh(AuthService.INACTIVE_ACCOUNT);
    }

    @Test
    void refreshWithAValidTokenSucceeds() {
        when(refreshTokenRepository.rotate(any(), any())).thenReturn(1);
        when(refreshTokenRepository.findByTokenHash("token-hash"))
                .thenReturn(Optional.of(token(user(User.STATUS_ACTIVE, "real-hash"))));

        assertThat(service.refresh("raw-token", null).response().email()).isEqualTo("user@example.com");
        assertOnlyRefresh(Outcomes.SUCCESS);
    }

    private void assertRejected(LoginRequest request) {
        assertThatThrownBy(() -> service.login(request, null))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.getReason()).isEqualTo("invalid email or password");
                });
    }

    private void assertRefreshRejected(String rawToken) {
        assertThatThrownBy(() -> service.refresh(rawToken, null))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.getReason()).isEqualTo("invalid or expired refresh token");
                });
    }

    private void assertOnlyLogin(String outcome) {
        assertOnly(AuthService.LOGIN_METRIC, outcome);
    }

    private void assertOnlyRefresh(String outcome) {
        assertOnly(AuthService.REFRESH_METRIC, outcome);
    }

    /** That outcome counted once, every other outcome of every auth metric not at all. */
    private void assertOnly(String metric, String outcome) {
        for (Counter counter : Search.in(meterRegistry).counters()) {
            boolean expected = counter.getId().getName().equals(metric)
                    && counter.getId().getTag(Outcomes.LABEL).equals(outcome);
            assertThat(counter.count()).as(counter.getId().toString()).isEqualTo(expected ? 1 : 0);
        }
    }

    private static User user(String status, String passwordHash) {
        User user = new User();
        user.setId(1L);
        user.setEmail("user@example.com");
        user.setStatus(status);
        user.setPasswordHash(passwordHash);
        return user;
    }

    private static RefreshToken token(User user) {
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setFamilyId(UUID.randomUUID());
        token.setFamilyStartedAt(Instant.now());
        return token;
    }
}
