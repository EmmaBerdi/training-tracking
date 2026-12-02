package com.training.tracking.service;

import com.training.tracking.dto.auth.AuthResponse;

/**
 * A session just started: the body the client reads, and the refresh token, which goes out only as
 * an HttpOnly cookie so no script on the page can read it.
 */
public record AuthSession(AuthResponse response, String refreshToken) {
}
