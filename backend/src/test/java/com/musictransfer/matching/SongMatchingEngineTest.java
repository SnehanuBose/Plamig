package com.musictransfer.matching;

import com.musictransfer.config.AppProperties;
import com.musictransfer.integration.common.DestinationTrackCandidate;
import com.musictransfer.integration.common.NormalizedTrackQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongMatchingEngineTest {

    private SongMatchingEngine engine;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        engine = new SongMatchingEngine(
                new TrackMetadataNormalizer(),
                new SimilarityCalculator(),
                properties
        );
    }

    @Test
    void exactStudioArtTrackReceivesHighConfidence() {
        NormalizedTrackQuery query = new NormalizedTrackQuery(
                "Blinding Lights",
                "The Weeknd",
                List.of(),
                "After Hours",
                200_040,
                false,
                VersionType.STUDIO,
                null
        );
        DestinationTrackCandidate artTrack = new DestinationTrackCandidate(
                "vid-studio",
                "Blinding Lights",
                "The Weeknd",
                "After Hours",
                200_000,
                "Provided to YouTube by Universal Music Group After Hours",
                "10",
                true,
                true,
                true,
                "https://music.youtube.com/watch?v=vid-studio"
        );

        SongMatchingEngine.MatchEvaluation eval = engine.evaluate(query, List.of(artTrack));
        assertEquals(MatchStatus.AUTO_MATCHED, eval.matchStatus());
        assertEquals(ConfidenceCategory.HIGH, eval.confidenceCategory());
        assertEquals("vid-studio", eval.bestCandidate().destinationTrackId());
    }

    @Test
    void missingDestinationCandidatesYieldsUnmatched() {
        NormalizedTrackQuery query = new NormalizedTrackQuery(
                "Rare Indie Track", "Obscure Band", List.of(), "Demo EP", 210_000, false, VersionType.STUDIO, null
        );
        SongMatchingEngine.MatchEvaluation eval = engine.evaluate(query, List.of());
        assertEquals(MatchStatus.UNMATCHED, eval.matchStatus());
        assertEquals(ConfidenceCategory.LOW, eval.confidenceCategory());
        assertNull(eval.bestCandidate());
    }

    @Test
    void multiplePossibleMatchesWithDurationOrTitleAmbiguityRequireManualReview() {
        NormalizedTrackQuery query = new NormalizedTrackQuery(
                "Numb", "Linkin Park", List.of(), "Meteora", 185_000, false, VersionType.STUDIO, null
        );
        DestinationTrackCandidate extendedClip = new DestinationTrackCandidate(
                "vid-1", "Linkin Park - Numb (Official Video)", "Linkin Park", null,
                222_000, "Official music video with intro", "10", false, true, true, "url1"
        );
        DestinationTrackCandidate altClip = new DestinationTrackCandidate(
                "vid-2", "Numb (Alternative Edit)", "Linkin Park Archive", null,
                195_000, "", "10", false, true, true, "url2"
        );

        SongMatchingEngine.MatchEvaluation eval = engine.evaluate(query, List.of(extendedClip, altClip));
        assertEquals(MatchStatus.MANUAL_REVIEW_REQUIRED, eval.matchStatus());
        assertEquals(ConfidenceCategory.MEDIUM, eval.confidenceCategory());
        assertEquals(2, eval.topCandidates().size());
    }

    @Test
    void liveVersionIsPenalizedWhenStudioRequestedAndPreferredWhenLiveRequested() {
        DestinationTrackCandidate liveCandidate = new DestinationTrackCandidate(
                "vid-live",
                "Hotel California (Live at The Forum)",
                "Eagles",
                null,
                390_000,
                "Live performance",
                "10",
                false,
                true,
                true,
                "url-live"
        );

        NormalizedTrackQuery studioRequest = new NormalizedTrackQuery(
                "Hotel California", "Eagles", List.of(), "Hotel California", 391_000, false, VersionType.STUDIO, null
        );
        SongMatchingEngine.MatchEvaluation studioEval = engine.evaluate(studioRequest, List.of(liveCandidate));
        assertTrue(studioEval.confidenceCategory() != ConfidenceCategory.HIGH,
                "Live recording must never silently auto-match a studio request");

        NormalizedTrackQuery liveRequest = new NormalizedTrackQuery(
                "Hotel California (Live)", "Eagles", List.of(), "Live Album", 390_000, false, VersionType.LIVE, null
        );
        SongMatchingEngine.MatchEvaluation liveEval = engine.evaluate(liveRequest, List.of(liveCandidate));
        assertEquals(MatchStatus.AUTO_MATCHED, liveEval.matchStatus());
    }

    @Test
    void remixAndKaraokeVersionsNeverSilentlySubstituteOriginalStudioTrack() {
        DestinationTrackCandidate remix = new DestinationTrackCandidate(
                "vid-remix",
                "Levitating (Club Remix)",
                "Dua Lipa",
                null,
                203_000,
                "Remix",
                "10",
                false,
                true,
                true,
                "url-remix"
        );
        DestinationTrackCandidate karaoke = new DestinationTrackCandidate(
                "vid-karaoke",
                "Levitating (Karaoke Version)",
                "Sing Along",
                null,
                203_000,
                "Karaoke instrumental",
                "10",
                false,
                true,
                true,
                "url-karaoke"
        );

        NormalizedTrackQuery studioRequest = new NormalizedTrackQuery(
                "Levitating", "Dua Lipa", List.of(), "Future Nostalgia", 203_000, false, VersionType.STUDIO, null
        );
        SongMatchingEngine.MatchEvaluation eval = engine.evaluate(studioRequest, List.of(karaoke, remix));
        assertTrue(eval.confidenceCategory() != ConfidenceCategory.HIGH);
        assertNotNull(eval.topCandidates());
        assertEquals(ConfidenceCategory.LOW,
                eval.topCandidates().stream()
                        .filter(c -> c.destinationTrackId().equals("vid-karaoke"))
                        .findFirst().orElseThrow().confidenceCategory());

        NormalizedTrackQuery remixRequest = new NormalizedTrackQuery(
                "Levitating (Remix)", "Dua Lipa", List.of(), "Club Future Nostalgia", 203_000, false, VersionType.REMIX, null
        );
        SongMatchingEngine.MatchEvaluation remixEval = engine.evaluate(remixRequest, List.of(remix));
        assertEquals(MatchStatus.AUTO_MATCHED, remixEval.matchStatus());
    }
}
