package com.musictransfer.matching;

import com.musictransfer.track.TrackEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Stores per-position matching state, confidence score, and suggested destination candidates for a transfer job.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "track_matches")
public class TrackMatchEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "transfer_job_id", nullable = false)
    private UUID transferJobId;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "track_id", nullable = false)
    private TrackEntity track;

    @Column(name = "position_index", nullable = false)
    private int positionIndex;

    @Column(name = "is_playable_source", nullable = false)
    private boolean playableSource = true;

    @Column(name = "source_unavailable_reason", length = 255)
    private String sourceUnavailableReason;

    @Column(name = "selected_destination_track_id", length = 255)
    private String selectedDestinationTrackId;

    @Column(name = "selected_destination_title", length = 500)
    private String selectedDestinationTitle;

    @Column(name = "selected_destination_artist", length = 300)
    private String selectedDestinationArtist;

    @Column(name = "selected_destination_album", length = 500)
    private String selectedDestinationAlbum;

    @Column(name = "selected_destination_duration_ms")
    private Integer selectedDestinationDurationMs;

    @Column(name = "selected_channel_title", length = 255)
    private String selectedChannelTitle;

    @Column(name = "selected_is_art_track", nullable = false)
    private boolean selectedArtTrack;

    @Column(name = "confidence_score", nullable = false)
    private double confidenceScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_status", nullable = false, length = 32)
    private MatchStatus matchStatus;

    @Column(name = "candidates_json", columnDefinition = "TEXT")
    private String candidatesJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }
}
