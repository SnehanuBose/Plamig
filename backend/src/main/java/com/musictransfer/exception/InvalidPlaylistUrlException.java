package com.musictransfer.exception;

/**
 * Thrown when a submitted playlist URL or identifier cannot be parsed for the requested platform.
 */
public class InvalidPlaylistUrlException extends BadRequestException {
    public InvalidPlaylistUrlException(String message) {
        super("INVALID_PLAYLIST_URL", message);
    }
}
