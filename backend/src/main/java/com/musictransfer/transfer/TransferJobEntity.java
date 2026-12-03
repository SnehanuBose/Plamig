package com.musictransfer.transfer;

import com.musictransfer.integration.common.PlatformType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Persistent record of a cross-platform playlist transfer job and its progress counters.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "transfer_jobs")
public class TransferJobEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_platform", nullable = false, length = 32)
    private PlatformType sourcePlatform;

    @Enumerated(EnumType.STRING)
    @Column(name = "destination_platform", nullable = false, length = 32)
    private PlatformType destinationPlatform;

    @Column(name = "source_playlist_id", nullable = false, length = 255)
    private String sourcePlaylistId;

    @Column(name = "source_playlist_name", nullable = false, length = 500)
    private String sourcePlaylistName;

    @Column(name = "source_playlist_image_url", length = 1000)
    private String sourcePlaylistImageUrl;

    @Column(name = "destination_playlist_id", length = 255)
    private String destinationPlaylistId;

    @Column(name = "destination_playlist_url", length = 1000)
    private String destinationPlaylistUrl;

    @Column(name = "destination_public", nullable = false)
    private boolean destinationPublic;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private TransferStatus status;

    @Column(name = "current_stage", nullable = false, length = 64)
    private String currentStage;

    @Column(name = "current_track_name", length = 500)
    private String currentTrackName;

    @Column(name = "processed_tracks", nullable = false)
    private int processedTracks;

    @Column(name = "total_tracks", nullable = false)
    private int totalTracks;

    @Column(name = "high_confidence_count", nullable = false)
    private int highConfidenceCount;

    @Column(name = "manual_required_count", nullable = false)
    private int manualRequiredCount;

    @Column(name = "unmatched_count", nullable = false)
    private int unmatchedCount;

    @Column(name = "successful_tracks", nullable = false)
    private int successfulTracks;

    @Column(name = "failed_tracks", nullable = false)
    private int failedTracks;

    @Column(name = "skipped_tracks", nullable = false)
    private int skippedTracks;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @PrePersist
    void prePersist() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
