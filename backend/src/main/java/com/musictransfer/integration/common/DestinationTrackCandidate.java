package com.musictransfer.integration.common;

/**
 * Destination candidate track returned by search and metadata enrichment calls.
 */
public record DestinationTrackCandidate(
        String destinationTrackId,
        String title,
        String artistOrChannel,
        String albumHint,
        int durationMs,
        String description,
        String categoryId,
        boolean artTrack,
        boolean embeddable,
        boolean regionAllowed,
        String externalUrl
) {
}
