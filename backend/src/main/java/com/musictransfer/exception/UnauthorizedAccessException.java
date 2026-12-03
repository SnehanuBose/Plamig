package com.musictransfer.exception;

/**
 * Thrown when the caller lacks an active session or connected platform authorization.
 */
public class UnauthorizedAccessException extends RuntimeException {
    private final String code;

    public UnauthorizedAccessException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
