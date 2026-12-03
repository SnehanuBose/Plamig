package com.musictransfer.matching;

import com.musictransfer.config.AppProperties;
import com.musictransfer.integration.common.DestinationTrackCandidate;
import com.musictransfer.integration.common.NormalizedTrackQuery;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Evaluates destination candidates using weighted metadata similarity and strict version guardrails.
 */
@Service
public class SongMatchingEngine {

    private final TrackMetadataNormalizer normalizer;
    private final SimilarityCalculator similarity;
    private final AppProperties properties;

    public SongMatchingEngine(
            TrackMetadataNormalizer normalizer,
            SimilarityCalculator similarity,
            AppProperties properties
    ) {
        this.normalizer = normalizer;
        this.similarity = similarity;
        this.properties = properties;
    }

    public MatchEvaluation evaluate(
            NormalizedTrackQuery sourceQuery,
            List<DestinationTrackCandidate> candidates
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return new MatchEvaluation(
                    MatchStatus.UNMATCHED,
                    ConfidenceCategory.LOW,
                    null,
                    0.0,
                    List.of()
            );
        }

        VersionType expectedVersion = sourceQuery.expectedVersion() != null
                ? sourceQuery.expectedVersion()
                : normalizer.detectPrimaryVersion(sourceQuery.title(), null);

        List<ScoredCandidate> scored = new ArrayList<>(candidates.size());
        for (DestinationTrackCandidate candidate : candidates) {
            scored.add(scoreCandidate(sourceQuery, expectedVersion, candidate));
        }

        scored.sort(Comparator.comparingDouble(ScoredCandidate::confidenceScore).reversed());
        int maxCandidates = Math.max(1, properties.getMatching().getMaxCandidates());
        List<ScoredCandidate> topCandidates = scored.size() > maxCandidates
                ? scored.subList(0, maxCandidates)
                : scored;

        ScoredCandidate best = topCandidates.getFirst();
        MatchStatus status = switch (best.confidenceCategory()) {
            case HIGH -> MatchStatus.AUTO_MATCHED;
            case MEDIUM -> MatchStatus.MANUAL_REVIEW_REQUIRED;
            case LOW -> MatchStatus.UNMATCHED;
        };

        return new MatchEvaluation(
                status,
                best.confidenceCategory(),
                best,
                best.confidenceScore(),
                topCandidates
        );
    }

    private ScoredCandidate scoreCandidate(
            NormalizedTrackQuery source,
            VersionType expectedVersion,
            DestinationTrackCandidate candidate
    ) {
        String sourceTitleNorm = normalizer.normalizeTitleForComparison(source.title());
        String sourceArtistNorm = normalizer.normalizeText(source.primaryArtist());
        String candidateTitleNorm = normalizer.extractCandidateSongTitle(
                candidate.title(),
                source.primaryArtist()
        );
        String candidateArtistNorm = normalizer.normalizeText(candidate.artistOrChannel());
        String candidateFullTitleNorm = normalizer.normalizeText(candidate.title());

        double titleScore = Math.max(
                similarity.textSimilarity(sourceTitleNorm, candidateTitleNorm),
                similarity.textSimilarity(sourceTitleNorm, candidateFullTitleNorm) * 0.90
        );

        double artistScore = similarity.textSimilarity(sourceArtistNorm, candidateArtistNorm);
        if (artistScore < 0.70 && !sourceArtistNorm.isBlank() && candidateFullTitleNorm.contains(sourceArtistNorm)) {
            // YouTube titles often carry "Artist - Title" while channelTitle is a label or distributor.
            artistScore = Math.max(artistScore, 0.85);
        }
        if (source.additionalArtists() != null && !source.additionalArtists().isEmpty()) {
            String fullCandidateContext = candidateArtistNorm + " " + candidateFullTitleNorm;
            long matchedFeatured = source.additionalArtists().stream()
                    .map(normalizer::normalizeText)
                    .filter(a -> !a.isBlank() && fullCandidateContext.contains(a))
                    .count();
            if (matchedFeatured > 0) {
                artistScore = Math.min(1.0, artistScore + 0.06);
            }
        }

        double durationScore = similarity.durationSimilarity(source.durationMs(), candidate.durationMs());

        String albumSourceNorm = normalizer.normalizeText(source.albumName());
        String candidateAlbumContext = normalizer.normalizeText(
                (candidate.albumHint() != null ? candidate.albumHint() : "")
                        + " "
                        + (candidate.description() != null ? candidate.description() : "")
        );
        double albumScore = similarity.albumSimilarity(albumSourceNorm, candidateAlbumContext);

        double baseWeighted = (0.38 * titleScore)
                + (0.30 * artistScore)
                + (0.22 * durationScore)
                + (0.10 * albumScore);

        VersionType candidateVersion = normalizer.detectPrimaryVersion(candidate.title(), candidate.description());
        List<String> warnings = new ArrayList<>();
        double score = baseWeighted;
        double hardScoreCap = 1.0;

        if (candidate.artTrack()) {
            score += 0.06;
        }

        if (candidate.categoryId() != null && !"10".equals(candidate.categoryId())) {
            score -= 0.40;
            hardScoreCap = Math.min(hardScoreCap, properties.getMatching().getHighConfidenceThreshold() - 0.12);
            warnings.add("Non-music YouTube category (" + candidate.categoryId() + ")");
        }

        if (!candidate.regionAllowed()) {
            score -= 0.50;
            hardScoreCap = Math.min(hardScoreCap, properties.getMatching().getMediumConfidenceThreshold() - 0.10);
            warnings.add("Region restricted");
        }

        if (candidateVersion == VersionType.KARAOKE || candidateVersion == VersionType.FAN_UPLOAD) {
            if (expectedVersion != candidateVersion) {
                score -= 0.55;
                hardScoreCap = Math.min(hardScoreCap, properties.getMatching().getMediumConfidenceThreshold() - 0.08);
                warnings.add("Disallowed " + candidateVersion.name().toLowerCase() + " upload");
            }
        } else if (isDistinctRecordingVariant(expectedVersion, candidateVersion)) {
            score -= 0.35;
            hardScoreCap = Math.min(hardScoreCap, properties.getMatching().getHighConfidenceThreshold() - 0.08);
            warnings.add("Version mismatch: expected " + expectedVersion + ", found " + candidateVersion);
        } else if (expectedVersion != VersionType.STUDIO && expectedVersion == candidateVersion) {
            score += 0.07;
        }

        if (Boolean.TRUE.equals(source.explicit()) && normalizer.indicatesCleanVersion(candidate.title())) {
            score -= 0.14;
            hardScoreCap = Math.min(hardScoreCap, properties.getMatching().getHighConfidenceThreshold() - 0.05);
            warnings.add("Clean/edited version when explicit track requested");
        }

        if (source.durationMs() > 0 && candidate.durationMs() > 0
                && Math.abs(source.durationMs() - candidate.durationMs()) > 30_000) {
            hardScoreCap = Math.min(hardScoreCap, properties.getMatching().getHighConfidenceThreshold() - 0.06);
            warnings.add("Duration differs by more than 30 seconds");
        }

        if (titleScore < 0.45 || artistScore < 0.35) {
            hardScoreCap = Math.min(hardScoreCap, properties.getMatching().getMediumConfidenceThreshold() - 0.05);
            warnings.add("Low core title/artist similarity");
        }

        double bounded = Math.max(0.0, Math.min(hardScoreCap, Math.min(1.0, score)));
        double rounded = Math.round(bounded * 1000.0) / 1000.0;
        ConfidenceCategory category = classify(rounded);

        String reason = String.format(
                "title=%.2f, artist=%.2f, duration=%.2f, version=%s%s",
                titleScore,
                artistScore,
                durationScore,
                candidateVersion,
                candidate.artTrack() ? " [ArtTrack]" : ""
        );

        return new ScoredCandidate(
                candidate.destinationTrackId(),
                candidate.title(),
                candidate.artistOrChannel(),
                candidate.albumHint(),
                candidate.durationMs(),
                candidate.artTrack(),
                candidateVersion,
                rounded,
                category,
                reason,
                candidate.externalUrl(),
                warnings
        );
    }

    private boolean isDistinctRecordingVariant(VersionType expected, VersionType actual) {
        if (expected == actual) {
            return false;
        }
        // Treat REMASTERED and RADIO_EDIT as compatible with STUDIO unless exact variant was live/remix/acoustic/instrumental/cover.
        boolean expectedCoreStudio = expected == VersionType.STUDIO || expected == VersionType.REMASTERED;
        boolean actualCoreStudio = actual == VersionType.STUDIO || actual == VersionType.REMASTERED;
        if (expectedCoreStudio && actualCoreStudio) {
            return false;
        }
        return true;
    }

    private ConfidenceCategory classify(double score) {
        if (score >= properties.getMatching().getHighConfidenceThreshold()) {
            return ConfidenceCategory.HIGH;
        }
        if (score >= properties.getMatching().getMediumConfidenceThreshold()) {
            return ConfidenceCategory.MEDIUM;
        }
        return ConfidenceCategory.LOW;
    }

    public record MatchEvaluation(
            MatchStatus matchStatus,
            ConfidenceCategory confidenceCategory,
            ScoredCandidate bestCandidate,
            double bestScore,
            List<ScoredCandidate> topCandidates
    ) {
    }
}
