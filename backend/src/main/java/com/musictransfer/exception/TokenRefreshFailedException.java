package com.musictransfer.exception;

import com.musictransfer.integration.common.PlatformType;

/**
 * Thrown when refreshing an expired OAuth token fails and the user must reconnect.
 */
public class TokenRefreshFailedException extends OAuthException {
    private final PlatformType platform;

    public TokenRefreshFailedException(PlatformType platform, String message, Throwable cause) {
        super("TOKEN_REFRESH_FAILED", message, cause);
        this.platform = platform;
    }

    public TokenRefreshFailedException(PlatformType platform, String message) {
        super("TOKEN_REFRESH_FAILED", message);
        this.platform = platform;
    }

    public PlatformType getPlatform() {
        return platform;
    }
}
