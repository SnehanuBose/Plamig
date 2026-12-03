package com.musictransfer.integration.common;

import java.util.List;

/**
 * Common abstraction for streaming platform adapters so orchestration stays platform-agnostic.
 */
public interface MusicPlatformAdapter {

    PlatformType getPlatformType();

    String buildAuthorizationUrl(String state);

    OAuthTokenBundle exchangeCodeForTokens(String code);

    OAuthTokenBundle refreshAccessToken(String refreshToken);

    PlatformUserProfile getCurrentUserProfile(String accessToken);

    String extractPlaylistId(String playlistUrlOrId);

    PlatformPlaylist getPlaylistMetadata(String accessToken, String playlistId);

    List<PlatformPlaylistItem> getPlaylistItems(String accessToken, String playlistId);

    List<DestinationTrackCandidate> searchTracks(String accessToken, NormalizedTrackQuery query, int maxResults);

    DestinationPlaylist createPlaylist(String accessToken, String title, String description, boolean isPublic);

    DestinationAddedItem addTrackToPlaylist(
            String accessToken,
            String playlistId,
            String destinationTrackId,
            int position
    );

    DestinationPlaylist getPlaylistDetails(String accessToken, String playlistId);

    List<String> getPlaylistTrackIds(String accessToken, String playlistId);
}
