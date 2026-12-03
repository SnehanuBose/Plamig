package com.musictransfer.integration.common;

/**
 * Supported streaming platforms (extensible for Apple Music, Deezer, Tidal, Amazon Music).
 */
public enum PlatformType {
    SPOTIFY,
    YOUTUBE_MUSIC,
    APPLE_MUSIC,
    DEEZER,
    TIDAL,
    AMAZON_MUSIC;

    public boolean isSupportedSource() {
        return this == SPOTIFY;
    }

    public boolean isSupportedDestination() {
        return this == YOUTUBE_MUSIC;
    }
}
