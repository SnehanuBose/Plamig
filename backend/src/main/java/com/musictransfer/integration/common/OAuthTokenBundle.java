package com.musictransfer.integration.common;

import java.time.Instant;

/**
 * OAuth token exchange or refresh payload returned by a platform authorization server.
 */
public record OAuthTokenBundle(
        String accessToken,
        String refreshToken,
        String tokenType,
        String scope,
        Instant expiresAt
) {
}
