package com.musictransfer.exception;

import com.musictransfer.integration.common.PlatformType;

/**
 * Thrown when a platform enforces temporary HTTP 429 rate limiting with optional Retry-After.
 */
public class RateLimitExceededException extends PlatformApiException {
    public RateLimitExceededException(PlatformType platform, String message, Long retryAfterSeconds) {
        super(platform, 429, "RATE_LIMIT_EXCEEDED", message, true, retryAfterSeconds, null);
    }
}
