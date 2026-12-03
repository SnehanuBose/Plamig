package com.musictransfer.playlist;

import com.musictransfer.exception.BadRequestException;
import com.musictransfer.integration.common.PlatformAdapterRegistry;
import com.musictransfer.integration.common.PlatformPlaylist;
import com.musictransfer.integration.common.PlatformPlaylistItem;
import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.integration.common.TokenAwarePlatformClient;
import com.musictransfer.security.CurrentUserService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Validates playlist URLs and fetches normalized playlist metadata and track previews.
 */
@Service
public class PlaylistPreviewService {

    private final CurrentUserService currentUserService;
    private final PlatformAdapterRegistry adapterRegistry;
    private final TokenAwarePlatformClient tokenClient;

    public PlaylistPreviewService(
            CurrentUserService currentUserService,
            PlatformAdapterRegistry adapterRegistry,
            TokenAwarePlatformClient tokenClient
    ) {
        this.currentUserService = currentUserService;
        this.adapterRegistry = adapterRegistry;
        this.tokenClient = tokenClient;
    }

    public PlaylistDtos.PlaylistPreviewResponse preview(PlatformType sourcePlatform, String playlistUrlOrId) {
        if (sourcePlatform == null || !sourcePlatform.isSupportedSource()) {
            throw new BadRequestException("UNSUPPORTED_SOURCE_PLATFORM", "Unsupported source platform: " + sourcePlatform);
        }
        UUID userId = currentUserService.requireCurrentUserId();
        String playlistId = adapterRegistry.getAdapter(sourcePlatform).extractPlaylistId(playlistUrlOrId);

        PlatformPlaylist metadata = tokenClient.execute(
                userId,
                sourcePlatform,
                (adapter, token) -> adapter.getPlaylistMetadata(token, playlistId)
        );
        List<PlatformPlaylistItem> items = tokenClient.execute(
                userId,
                sourcePlatform,
                (adapter, token) -> adapter.getPlaylistItems(token, playlistId)
        );

        int playableCount = (int) items.stream().filter(PlatformPlaylistItem::playable).count();
        int unavailableCount = items.size() - playableCount;

        List<PlaylistDtos.PlaylistTrackPreviewDto> trackDtos = items.stream()
                .map(item -> new PlaylistDtos.PlaylistTrackPreviewDto(
                        item.positionIndex(),
                        item.sourceTrackId(),
                        item.title(),
                        item.primaryArtist(),
                        item.additionalArtists(),
                        item.albumName(),
                        item.durationMs(),
                        item.explicit(),
                        item.playable(),
                        item.unavailableReason()
                ))
                .toList();

        return new PlaylistDtos.PlaylistPreviewResponse(
                sourcePlatform,
                metadata.playlistId(),
                metadata.name(),
                metadata.description(),
                metadata.imageUrl(),
                metadata.ownerDisplayName(),
                items.size(),
                playableCount,
                unavailableCount,
                metadata.externalUrl(),
                trackDtos
        );
    }
}
