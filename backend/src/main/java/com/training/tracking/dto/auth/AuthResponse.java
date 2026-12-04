package com.training.tracking.dto.auth;

import java.util.UUID;

/**
 * {@code admin} only decides whether the client shows the admin menu; the server checks it itself.
 * {@code userId} keys the copy of the account's data the client keeps for working offline. The
 * refresh token isn't part of it: it travels only as a cookie (see RefreshCookie).
 */
public record AuthResponse(
        String accessToken,
        long expiresIn,
        String email,
        String displayName,
        boolean admin,
        UUID userId
) {
}
