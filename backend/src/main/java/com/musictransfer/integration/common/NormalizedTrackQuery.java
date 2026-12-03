package com.musictransfer.integration.common;

import com.musictransfer.matching.VersionType;

import java.util.List;

/**
 * Normalized search specification passed to a destination platform adapter.
 */
public record NormalizedTrackQuery(
        String title,
        String primaryArtist,
        List<String> additionalArtists,
        String albumName,
        int durationMs,
        Boolean explicit,
        VersionType expectedVersion,
        String customQueryOverride,
        String sourceTrackId
) {
    public NormalizedTrackQuery(
            String title,
            String primaryArtist,
            List<String> additionalArtists,
            String albumName,
            int durationMs,
            Boolean explicit,
            VersionType expectedVersion,
            String customQueryOverride
    ) {
        this(title, primaryArtist, additionalArtists, albumName, durationMs, explicit, expectedVersion, customQueryOverride, null);
    }
}
