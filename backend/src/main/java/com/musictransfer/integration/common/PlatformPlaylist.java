package com.musictransfer.integration.common;

/**
 * Normalized playlist metadata returned by a source platform adapter.
 */
public record PlatformPlaylist(
        String playlistId,
        String name,
        String description,
        String imageUrl,
        String ownerId,
        String ownerDisplayName,
        int totalTracks,
        String externalUrl
) {
}
