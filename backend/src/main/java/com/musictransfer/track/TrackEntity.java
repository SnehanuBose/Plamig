package com.musictransfer.track;

import com.musictransfer.integration.common.PlatformType;
import com.musictransfer.matching.VersionType;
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
 * Normalized source track metadata deduplicated by (source_platform, source_track_id).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tracks")
public class TrackEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_platform", nullable = false, length = 32)
    private PlatformType sourcePlatform;

    @Column(name = "source_track_id", nullable = false, length = 255)
    private String sourceTrackId;

    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "primary_artist", nullable = false, length = 300)
    private String primaryArtist;

    @Column(name = "additional_artists", columnDefinition = "TEXT")
    private String additionalArtists;

    @Column(name = "album_name", length = 500)
    private String albumName;

    @Column(name = "duration_ms", nullable = false)
    private int durationMs;

    @Column(name = "explicit")
    private Boolean explicit;

    @Column(name = "isrc", length = 32)
    private String isrc;

    @Column(name = "normalized_title", nullable = false, length = 500)
    private String normalizedTitle;

    @Column(name = "normalized_artist", nullable = false, length = 300)
    private String normalizedArtist;

    @Enumerated(EnumType.STRING)
    @Column(name = "detected_version", nullable = false, length = 32)
    private VersionType detectedVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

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
