package com.musictransfer.exception;

import java.time.Instant;
import java.util.Map;

/**
 * Standardized error payload returned by all REST endpoints.
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        Map<String, String> fieldErrors
) {
}
