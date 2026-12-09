package com.training.tracking.security;

import java.util.UUID;

/** {@code sessionId} is the caller's refresh-token family; null for tokens issued before it was sent. */
public record UserPrincipal(Long id, String email, UUID sessionId) {
}
