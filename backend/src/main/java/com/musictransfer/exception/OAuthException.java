package com.musictransfer.exception;

/**
 * Thrown when OAuth authorization, state validation, or token exchange fails.
 */
public class OAuthException extends RuntimeException {
    private final String code;

    public OAuthException(String code, String message) {
        super(message);
        this.code = code;
    }

    public OAuthException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
