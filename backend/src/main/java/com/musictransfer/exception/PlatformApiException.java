package com.musictransfer.exception;

import com.musictransfer.integration.common.PlatformType;

/**
 * Represents a structured failure returned while communicating with a streaming platform API.
 */
public class PlatformApiException extends RuntimeException {

    private final PlatformType platform;
    private final int httpStatus;
    private final String errorCode;
    private final boolean retryable;
    private final Long retryAfterSeconds;

    public PlatformApiException(
            PlatformType platform,
            int httpStatus,
            String errorCode,
            String message,
            boolean retryable,
            Long retryAfterSeconds,
            Throwable cause
    ) {
        super(message, cause);
        this.platform = platform;
        this.httpStatus = httpStatus;
        this.errorCode = errorCode;
        this.retryable = retryable;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public PlatformApiException(
            PlatformType platform,
            int httpStatus,
            String errorCode,
            String message,
            boolean retryable
    ) {
        this(platform, httpStatus, errorCode, message, retryable, null, null);
    }

    public PlatformType getPlatform() {
        return platform;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public Long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
