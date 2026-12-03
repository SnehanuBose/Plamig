package com.musictransfer.playlist;

import com.musictransfer.integration.common.PlatformType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Request and response DTOs for playlist preview and retrieval endpoints.
 */
public final class PlaylistDtos {

    private PlaylistDtos() {
    }

    public record PlaylistPreviewRequest(
            @NotNull(message = "Source platform is required")
            PlatformType sourcePlatform,
            @NotBlank(message = "Playlist URL or ID is required")
            String playlistUrl
    ) {
    }

    public record PlaylistPreviewResponse(
            PlatformType sourcePlatform,
            String playlistId,
            String name,
            String description,
            String imageUrl,
            String ownerDisplayName,
            int totalTracks,
            int playableTracks,
            int unavailableTracks,
            String externalUrl,
            List<PlaylistTrackPreviewDto> tracks
    ) {
    }

    public record PlaylistTrackPreviewDto(
            int positionIndex,
            String sourceTrackId,
            String title,
            String primaryArtist,
            List<String> additionalArtists,
            String albumName,
            int durationMs,
            Boolean explicit,
            boolean playable,
            String unavailableReason
    ) {
    }
}
