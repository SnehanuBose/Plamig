package com.musictransfer.track;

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
 * Bounded (< 30 days) cache of destination candidate search results to conserve YouTube search quota
 * while complying with YouTube API Developer Policy Section III.E.4.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "destination_search_cache")
public class DestinationSearchCacheEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "destination_platform", nullable = false, length = 32)
    private PlatformType destinationPlatform;

    @Column(name = "query_key", nullable = false, length = 512)
    private String queryKey;

    @Column(name = "candidates_json", nullable = false, columnDefinition = "TEXT")
    private String candidatesJson;

    @Column(name = "cached_at", nullable = false)
    private Instant cachedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @PrePersist
    void prePersist() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (cachedAt == null) {
            cachedAt = Instant.now();
        }
    }
}
