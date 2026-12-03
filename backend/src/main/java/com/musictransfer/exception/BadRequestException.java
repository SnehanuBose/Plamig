package com.musictransfer.exception;

/**
 * Thrown when a client submits malformed input or requests an unsupported state transition.
 */
public class BadRequestException extends RuntimeException {
    private final String code;

    public BadRequestException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
