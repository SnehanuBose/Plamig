package com.musictransfer.track;

import com.musictransfer.integration.common.PlatformType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface DestinationSearchCacheRepository extends JpaRepository<DestinationSearchCacheEntity, UUID> {
    Optional<DestinationSearchCacheEntity> findByDestinationPlatformAndQueryKey(
            PlatformType destinationPlatform,
            String queryKey
    );

    void deleteByExpiresAtBefore(Instant cutoff);
}
