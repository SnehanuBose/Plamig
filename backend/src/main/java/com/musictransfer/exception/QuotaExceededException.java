package com.musictransfer.exception;

import com.musictransfer.integration.common.PlatformType;

/**
 * Thrown when a daily or account-level API quota bucket has been exhausted (non-retryable immediately).
 */
public class QuotaExceededException extends PlatformApiException {
    public QuotaExceededException(PlatformType platform, String message) {
        super(platform, 429, "QUOTA_EXCEEDED", message, false, null, null);
    }
}
