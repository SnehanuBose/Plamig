package com.musictransfer.playlist;

import com.musictransfer.integration.common.PlatformType;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for previewing source playlists before creating a transfer job.
 */
@RestController
@RequestMapping("/api/playlists")
public class PlaylistController {

    private final PlaylistPreviewService previewService;

    public PlaylistController(PlaylistPreviewService previewService) {
        this.previewService = previewService;
    }

    @PostMapping("/preview")
    public ResponseEntity<PlaylistDtos.PlaylistPreviewResponse> previewPlaylist(
            @Valid @RequestBody PlaylistDtos.PlaylistPreviewRequest request
    ) {
        return ResponseEntity.ok(previewService.preview(request.sourcePlatform(), request.playlistUrl()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PlaylistDtos.PlaylistPreviewResponse> getPlaylist(
            @PathVariable String id,
            @RequestParam(defaultValue = "SPOTIFY") PlatformType platform
    ) {
        return ResponseEntity.ok(previewService.preview(platform, id));
    }
}
