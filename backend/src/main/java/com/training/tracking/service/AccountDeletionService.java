package com.training.tracking.service;

import com.training.tracking.domain.AccountRestoreToken;
import com.training.tracking.domain.User;
import com.training.tracking.dto.auth.AccountRestoreDto;
import com.training.tracking.repository.AccountRestoreTokenRepository;
import com.training.tracking.repository.RefreshTokenRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * A user deleting their own account. The account is locked at once and removed only once the
 * grace period has passed, until when a link mailed to its address brings it back — in case it was
 * someone else who knew the password.
 */
@Service
public class AccountDeletionService {

    private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AccountRestoreTokenRepository restoreTokenRepository;
    private final AccountDataService accountDataService;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;
    private final Duration grace;
    private final String publicUrl;
    private final SecureRandom random = new SecureRandom();

    public AccountDeletionService(UserRepository userRepository,
                                  RefreshTokenRepository refreshTokenRepository,
                                  AccountRestoreTokenRepository restoreTokenRepository,
                                  AccountDataService accountDataService,
                                  AuthService authService,
                                  PasswordEncoder passwordEncoder,
                                  JwtService jwtService,
                                  ApplicationEventPublisher events,
                                  TransactionTemplate transactionTemplate,
                                  @Value("${app.account-deletion.grace}") Duration grace,
                                  @Value("${app.public-url}") String publicUrl) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.restoreTokenRepository = restoreTokenRepository;
        this.accountDataService = accountDataService;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.events = events;
        this.transactionTemplate = transactionTemplate;
        this.grace = grace;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /**
     * Locks the account and ends every session at its next refresh; an access token already handed
     * out stays valid until it expires (app.jwt.access-token-ttl), as after "log out everywhere".
     */
    @Transactional
    public void request(Long userId, String password) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!user.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "account is not active");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "current password is wrong");
        }
        // Nobody would be left to manage accounts, or to make a new admin.
        if (user.isAdmin() && userRepository.countAdminsByStatusExcept(User.STATUS_ACTIVE, user.getId()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "last admin");
        }

        Instant now = Instant.now();
        Instant dueAt = now.plus(grace);
        user.setStatus(User.STATUS_DELETION_PENDING);
        user.setDeletionDueAt(dueAt);
        userRepository.save(user);
        refreshTokenRepository.revokeAllForUser(user.getId());

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AccountRestoreToken restoreToken = new AccountRestoreToken();
        restoreToken.setUserId(user.getId());
        restoreToken.setTokenHash(jwtService.hashToken(token));
        restoreToken.setExpiresAt(dueAt);
        restoreToken.setCreatedAt(now);
        restoreTokenRepository.save(restoreToken);

        // A fragment, like an invitation link, so the token stays out of the proxies' access logs.
        events.publishEvent(new AccountDeletionRequested(user.getEmail(), publicUrl + "/#restore=" + token, dueAt));
    }

    @Transactional(readOnly = true)
    public AccountRestoreDto lookup(String token) {
        User user = findRestorable(token, false);
        return new AccountRestoreDto(user.getEmail(), user.getDeletionDueAt());
    }

    /** Unlocks the account under a new password and signs the caller in; the link is used up. */
    @Transactional
    public AuthSession restore(String token, String newPassword, String userAgent) {
        User user = findRestorable(token, true);
        user.setStatus(User.STATUS_ACTIVE);
        user.setDeletionDueAt(null);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);
        restoreTokenRepository.deleteAllByUserId(user.getId());
        return authService.issueTokens(user, userAgent);
    }

    /**
     * Removes every account whose grace period is over, each in a transaction of its own, so one
     * that fails doesn't keep the others.
     *
     * @return how many were removed
     */
    public int purgeDue() {
        int deleted = 0;
        for (User due : userRepository.findAllByStatusAndDeletionDueAtLessThanEqual(
                User.STATUS_DELETION_PENDING, Instant.now())) {
            try {
                Boolean removed = transactionTemplate.execute(status -> purge(due.getId()));
                if (Boolean.TRUE.equals(removed)) {
                    deleted++;
                }
            } catch (RuntimeException e) {
                log.error("Could not delete account {} after its grace period", due.getExternalId(), e);
            }
        }
        return deleted;
    }

    /** Checked again under the row lock, in case the link restored the account in the meantime. */
    private boolean purge(Long userId) {
        User user = userRepository.findByIdForUpdate(userId).orElse(null);
        if (user == null || !User.STATUS_DELETION_PENDING.equals(user.getStatus())
                || user.getDeletionDueAt().isAfter(Instant.now())) {
            return false;
        }
        accountDataService.deleteAccount(user);
        return true;
    }

    /** One answer for every reason a link fails, so it can't be used to probe accounts. */
    private User findRestorable(String token, boolean lock) {
        AccountRestoreToken restoreToken = restoreTokenRepository.findByTokenHash(jwtService.hashToken(token))
                .filter(stored -> stored.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(AccountDeletionService::invalidLink);
        Long userId = restoreToken.getUserId();
        return (lock ? userRepository.findByIdForUpdate(userId) : userRepository.findById(userId))
                .filter(user -> User.STATUS_DELETION_PENDING.equals(user.getStatus()))
                .orElseThrow(AccountDeletionService::invalidLink);
    }

    private static ResponseStatusException invalidLink() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid or expired link");
    }
}
