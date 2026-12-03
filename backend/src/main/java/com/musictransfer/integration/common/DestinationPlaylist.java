package com.musictransfer.integration.common;

/**
 * Normalized destination playlist metadata after creation or verification.
 */
public record DestinationPlaylist(
        String playlistId,
        String title,
        String externalUrl,
        int itemCount
) {
}
