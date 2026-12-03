package com.musictransfer.track;

import com.musictransfer.integration.common.PlatformType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TrackRepository extends JpaRepository<TrackEntity, UUID> {
    Optional<TrackEntity> findBySourcePlatformAndSourceTrackId(PlatformType sourcePlatform, String sourceTrackId);
}
