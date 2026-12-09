package com.training.tracking.service;

import com.training.tracking.dto.auth.AccountSessionDto;
import com.training.tracking.repository.RefreshTokenRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The devices an account is signed in on. A session is a refresh-token family; ending one revokes
 * it, so the device is signed out at its next refresh, like after "log out everywhere".
 */
@Service
public class AccountSessionService {

    private final RefreshTokenRepository refreshTokenRepository;

    public AccountSessionService(RefreshTokenRepository refreshTokenRepository) {
        this.refreshTokenRepository = refreshTokenRepository;
    }

    /** {@code currentSessionId} is null for an access token from before sessions were listed. */
    @Transactional(readOnly = true)
    public List<AccountSessionDto> list(Long userId, UUID currentSessionId) {
        return refreshTokenRepository.findLiveByUserId(userId, Instant.now()).stream()
                .map(token -> new AccountSessionDto(token.getFamilyId(), token.getUserAgent(),
                        token.getFamilyStartedAt(), token.getCreatedAt(),
                        token.getFamilyId().equals(currentSessionId)))
                .toList();
    }

    /** The caller's own session is ended by logging out, which also clears its cookie. */
    @Transactional
    public void revoke(Long userId, UUID currentSessionId, UUID sessionId) {
        if (sessionId.equals(currentSessionId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "log out to end this session");
        }
        if (refreshTokenRepository.revokeFamilyOfUser(sessionId, userId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such session");
        }
    }
}
