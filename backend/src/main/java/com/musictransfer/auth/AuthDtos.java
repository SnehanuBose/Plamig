package com.musictransfer.auth;

import com.musictransfer.integration.common.PlatformType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Public-safe authentication status DTOs (never exposes OAuth access or refresh tokens).
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record AuthStatusResponse(
            boolean authenticated,
            UUID userId,
            String username,
            String email,
            List<ConnectedPlatformDto> connectedAccounts
    ) {
    }

    public record ConnectedPlatformDto(
            PlatformType platform,
            String platformUserId,
            String displayName,
            String channelId,
            String channelTitle,
            Instant expiresAt,
            boolean tokenExpired
    ) {
    }
}
