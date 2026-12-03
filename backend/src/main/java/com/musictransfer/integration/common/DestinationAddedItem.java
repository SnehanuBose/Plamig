package com.musictransfer.integration.common;

/**
 * Result of adding a single item to a destination playlist.
 */
public record DestinationAddedItem(
        String playlistItemId,
        String destinationTrackId,
        int position
) {
}
