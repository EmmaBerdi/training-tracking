package com.training.tracking.service;

import com.training.tracking.domain.User;
import com.training.tracking.repository.AccountRestoreTokenRepository;
import com.training.tracking.repository.RefreshTokenRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The rule that keeps one admin around, apart from the flow tests: their database holds whatever
 * admins other tests left behind.
 */
class AccountDeletionServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final RefreshTokenRepository refreshTokenRepository = mock(RefreshTokenRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AccountDeletionService service = new AccountDeletionService(userRepository,
            refreshTokenRepository, mock(AccountRestoreTokenRepository.class), mock(AccountDataService.class),
            mock(AuthService.class), passwordEncoder, mock(JwtService.class), events,
            mock(TransactionTemplate.class), Duration.ofDays(7), "http://localhost:5500/");

    @Test
    void theLastActiveAdminCannotDeleteThemself() {
        User admin = admin();
        when(userRepository.countAdminsByStatusExcept(User.STATUS_ACTIVE, 1L)).thenReturn(0L);

        assertThatThrownBy(() -> service.request(1L, "password"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(admin.getStatus()).isEqualTo(User.STATUS_ACTIVE);
        verify(refreshTokenRepository, never()).revokeAllForUser(anyLong());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void anAdminMayLeaveWhileAnotherRemains() {
        User admin = admin();
        when(userRepository.countAdminsByStatusExcept(User.STATUS_ACTIVE, 1L)).thenReturn(1L);

        service.request(1L, "password");

        assertThat(admin.getStatus()).isEqualTo(User.STATUS_DELETION_PENDING);
        verify(events).publishEvent(any(AccountDeletionRequested.class));
    }

    private User admin() {
        User user = new User();
        user.setId(1L);
        user.setEmail("admin@example.com");
        user.setPasswordHash("hash");
        user.setAdmin(true);
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "hash")).thenReturn(true);
        return user;
    }
}
