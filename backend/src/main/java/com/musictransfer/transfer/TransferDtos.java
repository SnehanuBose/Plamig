package com.musictransfer.transfer;

import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.matching.MatchStatus;
import com.musictransfer.matching.ScoredCandidate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * REST request and response contracts for transfer orchestration, match review, and results.
 */
public final class TransferDtos {

    private TransferDtos() {
    }

    public record StartTransferRequest(
            @NotNull(message = "Source platform is required")
            PlatformType sourcePlatform,
            @NotNull(message = "Destination platform is required")
            PlatformType destinationPlatform,
            @NotBlank(message = "Playlist URL or ID is required")
            String playlistUrl,
            boolean destinationPublic,
            boolean autoExecuteIfAllHighConfidence
    ) {
    }

    public record TransferJobResponse(
            UUID id,
            PlatformType sourcePlatform,
            PlatformType destinationPlatform,
            String sourcePlaylistId,
            String sourcePlaylistName,
            String sourcePlaylistImageUrl,
            String destinationPlaylistId,
            String destinationPlaylistUrl,
            boolean destinationPublic,
            TransferStatus status,
            String currentStage,
            String currentTrackName,
            int processedTracks,
            int totalTracks,
            int highConfidenceCount,
            int manualRequiredCount,
            int unmatchedCount,
            int successfulTracks,
            int failedTracks,
            int skippedTracks,
            String errorMessage,
            Instant createdAt,
            Instant completedAt
    ) {
    }

    public record TransferStatusResponse(
            UUID id,
            TransferStatus status,
            String currentStage,
            String currentTrackName,
            int processedTracks,
            int totalTracks,
            int highConfidenceCount,
            int manualRequiredCount,
            int unmatchedCount,
            int successfulTracks,
            int failedTracks,
            int skippedTracks,
            String destinationPlaylistId,
            String destinationPlaylistUrl,
            String errorMessage
    ) {
    }

    public record TrackMatchDto(
            UUID id,
            int positionIndex,
            String sourceTrackId,
            String title,
            String primaryArtist,
            String additionalArtists,
            String albumName,
            int durationMs,
            Boolean explicit,
            boolean playableSource,
            String sourceUnavailableReason,
            MatchStatus matchStatus,
            double confidenceScore,
            String selectedDestinationTrackId,
            String selectedDestinationTitle,
            String selectedDestinationArtist,
            String selectedDestinationAlbum,
            Integer selectedDestinationDurationMs,
            String selectedChannelTitle,
            boolean selectedArtTrack,
            List<ScoredCandidate> candidates
    ) {
    }

    public record UpdateTrackMatchRequest(
            @NotNull(message = "Action is required")
            MatchResolutionAction action,
            String destinationTrackId,
            String destinationTitle,
            String destinationArtist,
            Integer destinationDurationMs
    ) {
    }

    public enum MatchResolutionAction {
        SELECT_CANDIDATE,
        SKIP
    }

    public record ManualSearchRequest(
            @NotBlank(message = "Search query is required")
            String query
    ) {
    }

    public record TransferResultItemDto(
            UUID id,
            int positionIndex,
            String sourceTrackId,
            String sourceTitle,
            String sourceArtist,
            String destinationTrackId,
            String destinationTitle,
            String destinationUrl,
            TransferItemStatus status,
            int attemptCount,
            boolean verified,
            String errorMessage
    ) {
    }

    public record TransferResultsResponse(
            UUID transferJobId,
            TransferStatus status,
            String sourcePlaylistName,
            String destinationPlaylistId,
            String destinationPlaylistUrl,
            int totalTracks,
            int successfulTracks,
            int unmatchedTracks,
            int skippedTracks,
            int failedTracks,
            List<TransferResultItemDto> items
    ) {
    }
}
