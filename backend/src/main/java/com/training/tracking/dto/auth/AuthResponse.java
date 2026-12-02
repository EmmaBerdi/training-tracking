package com.training.tracking.dto.auth;

/**
 * {@code admin} only decides whether the client shows the admin menu; the server checks it itself.
 * {@code userId} keys the copy of the account's data the client keeps for working offline.
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        long expiresIn,
        String email,
        String displayName,
        boolean admin,
        long userId
) {
}
