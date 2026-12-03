package com.musictransfer.matching;

import java.util.List;

/**
 * Scored destination candidate persisted as JSON for manual review and explainability.
 */
public record ScoredCandidate(
        String destinationTrackId,
        String title,
        String artistOrChannel,
        String albumHint,
        int durationMs,
        boolean artTrack,
        VersionType detectedVersion,
        double confidenceScore,
        ConfidenceCategory confidenceCategory,
        String matchReason,
        String externalUrl,
        List<String> warnings
) {
}
