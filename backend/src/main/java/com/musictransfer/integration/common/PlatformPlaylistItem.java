package com.musictransfer.integration.common;

import java.util.List;

/**
 * Normalized track item extracted from a source playlist in original playlist order.
 */
public record PlatformPlaylistItem(
        int positionIndex,
        String sourceTrackId,
        String title,
        String primaryArtist,
        List<String> additionalArtists,
        String albumName,
        int durationMs,
        Boolean explicit,
        String isrc,
        boolean playable,
        String unavailableReason
) {
}
