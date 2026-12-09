package com.training.tracking.service;

import com.training.tracking.domain.AccountRestoreToken;
import com.training.tracking.domain.EmailChangeRequest;
import com.training.tracking.domain.PasswordResetToken;
import com.training.tracking.domain.RefreshToken;
import com.training.tracking.domain.User;
import com.training.tracking.repository.AccountRestoreTokenRepository;
import com.training.tracking.repository.EmailChangeRequestRepository;
import com.training.tracking.repository.PasswordResetTokenRepository;
import com.training.tracking.repository.RefreshTokenRepository;
import com.training.tracking.repository.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class TokenCleanupTest {

    @Autowired
    private TokenCleanup tokenCleanup;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordResetTokenRepository resetTokenRepository;

    @Autowired
    private EmailChangeRequestRepository emailChangeRequestRepository;

    @Autowired
    private AccountRestoreTokenRepository restoreTokenRepository;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void deletesExpiredRefreshTokensAndKeepsRevokedOnesUntilTheyExpire() {
        User user = user("cleanup-refresh@example.com");
        Instant now = Instant.now();
        Long expiredRevoked = refreshToken(user, now.minus(Duration.ofHours(1)), true);
        Long expiredActive = refreshToken(user, now.minus(Duration.ofHours(1)), false);
        Long revoked = refreshToken(user, now.plus(Duration.ofDays(10)), true);
        Long valid = refreshToken(user, now.plus(Duration.ofDays(10)), false);

        tokenCleanup.purge();

        assertFalse(refreshTokenRepository.existsById(expiredRevoked));
        assertFalse(refreshTokenRepository.existsById(expiredActive));
        assertTrue(refreshTokenRepository.existsById(revoked));
        assertTrue(refreshTokenRepository.existsById(valid));
    }

    @Test
    void deletesOldResetCodesAndKeepsWhatTheHourlyLimitCounts() {
        User user = user("cleanup-reset@example.com");
        Instant now = Instant.now();
        Long old = resetCode(user, now.minus(Duration.ofDays(2)));
        for (int i = 0; i < PasswordService.MAX_REQUESTS_PER_HOUR; i++) {
            resetCode(user, now.minus(Duration.ofMinutes(30)));
        }

        tokenCleanup.purge();

        assertFalse(resetTokenRepository.existsById(old));
        assertEquals(PasswordService.MAX_REQUESTS_PER_HOUR, resetTokenRepository
                .countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1))));
    }

    @Test
    void deletesOldEmailChangeRequestsAndKeepsWhatTheHourlyLimitCounts() {
        User user = user("cleanup-email@example.com");
        Instant now = Instant.now();
        Long old = emailChangeRequest(user, now.minus(Duration.ofDays(2)));
        for (int i = 0; i < PasswordService.MAX_REQUESTS_PER_HOUR; i++) {
            emailChangeRequest(user, now.minus(Duration.ofMinutes(30)));
        }

        tokenCleanup.purge();

        assertFalse(emailChangeRequestRepository.existsById(old));
        assertEquals(PasswordService.MAX_REQUESTS_PER_HOUR, emailChangeRequestRepository
                .countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1))));
    }

    @Test
    void countsWhatItDeletesByKind() {
        assertThat(meterRegistry.find(TokenCleanup.METRIC).counters())
                .extracting(counter -> counter.getId().getTag(TokenCleanup.KIND))
                .containsExactlyInAnyOrder("refresh_token", "reset_code", "email_change", "account");
        User user = user("cleanup-metric@example.com");
        Instant longAgo = Instant.now().minus(Duration.ofDays(2));
        refreshToken(user, longAgo, false);
        refreshToken(user, longAgo, true);
        resetCode(user, longAgo);
        emailChangeRequest(user, longAgo);
        double refreshTokens = deleted(TokenCleanup.REFRESH_TOKEN);
        double resetCodes = deleted(TokenCleanup.RESET_CODE);
        double emailChanges = deleted(TokenCleanup.EMAIL_CHANGE);

        tokenCleanup.purge();

        // At least: other tests in this context may have left expired rows behind.
        assertThat(deleted(TokenCleanup.REFRESH_TOKEN)).isGreaterThanOrEqualTo(refreshTokens + 2);
        assertThat(deleted(TokenCleanup.RESET_CODE)).isGreaterThanOrEqualTo(resetCodes + 1);
        assertThat(deleted(TokenCleanup.EMAIL_CHANGE)).isGreaterThanOrEqualTo(emailChanges + 1);
    }

    @Test
    void removesAccountsWhoseDeletionIsDueWithTheirDataAndKeepsTheOthers() {
        Instant now = Instant.now();
        User due = pendingDeletion("cleanup-due@example.com", now.minus(Duration.ofMinutes(1)));
        refreshToken(due, now.plus(Duration.ofDays(10)), true);
        restoreToken(due, due.getDeletionDueAt());
        User waiting = pendingDeletion("cleanup-waiting@example.com", now.plus(Duration.ofDays(1)));
        User active = user("cleanup-active@example.com");
        double accounts = deleted(TokenCleanup.ACCOUNT);

        tokenCleanup.purge();

        assertFalse(userRepository.existsById(due.getId()));
        assertThat(restoreTokenRepository.findAll()).noneMatch(token -> token.getUserId().equals(due.getId()));
        assertTrue(userRepository.existsById(waiting.getId()));
        assertTrue(userRepository.existsById(active.getId()));
        assertThat(deleted(TokenCleanup.ACCOUNT)).isGreaterThanOrEqualTo(accounts + 1);
    }

    private double deleted(String kind) {
        return meterRegistry.get(TokenCleanup.METRIC).tag(TokenCleanup.KIND, kind).counter().count();
    }

    private User user(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("unused");
        user.setCreatedAt(Instant.now());
        return userRepository.save(user);
    }

    private User pendingDeletion(String email, Instant dueAt) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("unused");
        user.setCreatedAt(Instant.now());
        user.setStatus(User.STATUS_DELETION_PENDING);
        user.setDeletionDueAt(dueAt);
        return userRepository.save(user);
    }

    private void restoreToken(User user, Instant expiresAt) {
        AccountRestoreToken token = new AccountRestoreToken();
        token.setUserId(user.getId());
        token.setTokenHash(UUID.randomUUID().toString());
        token.setExpiresAt(expiresAt);
        token.setCreatedAt(Instant.now());
        restoreTokenRepository.save(token);
    }

    private Long refreshToken(User user, Instant expiresAt, boolean revoked) {
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setFamilyId(UUID.randomUUID());
        token.setFamilyStartedAt(expiresAt.minus(Duration.ofDays(30)));
        token.setTokenHash(UUID.randomUUID().toString());
        token.setExpiresAt(expiresAt);
        token.setRevoked(revoked);
        token.setCreatedAt(expiresAt.minus(Duration.ofDays(30)));
        return refreshTokenRepository.save(token).getId();
    }

    private Long resetCode(User user, Instant createdAt) {
        PasswordResetToken token = new PasswordResetToken();
        token.setUserId(user.getId());
        token.setCodeHash("unused");
        token.setExpiresAt(createdAt.plus(PasswordService.CODE_TTL));
        token.setAttempts(0);
        token.setCreatedAt(createdAt);
        return resetTokenRepository.save(token).getId();
    }

    private Long emailChangeRequest(User user, Instant createdAt) {
        EmailChangeRequest request = new EmailChangeRequest();
        request.setUserId(user.getId());
        request.setNewEmail("new-" + UUID.randomUUID() + "@example.com");
        request.setCodeHash("unused");
        request.setExpiresAt(createdAt.plus(PasswordService.CODE_TTL));
        request.setAttempts(0);
        request.setCreatedAt(createdAt);
        return emailChangeRequestRepository.save(request).getId();
    }
}
