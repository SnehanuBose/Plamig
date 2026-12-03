package com.musictransfer.exception;

/**
 * Thrown when an entity does not exist or is not visible to the current user.
 */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
