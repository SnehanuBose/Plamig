package com.musictransfer.transfer;

import com.musictransfer.matching.TrackMatchEntity;
import com.musictransfer.track.TrackEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Idempotent per-position transfer execution and verification record.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "transfer_results")
public class TransferResultEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "transfer_job_id", nullable = false)
    private UUID transferJobId;

    @OneToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "track_match_id", nullable = false)
    private TrackMatchEntity trackMatch;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "track_id", nullable = false)
    private TrackEntity track;

    @Column(name = "position_index", nullable = false)
    private int positionIndex;

    @Column(name = "destination_track_id", length = 255)
    private String destinationTrackId;

    @Column(name = "destination_playlist_item_id", length = 255)
    private String destinationPlaylistItemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TransferItemStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "verified", nullable = false)
    private boolean verified;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void prePersist() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        updatedAt = Instant.now();
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }
}
