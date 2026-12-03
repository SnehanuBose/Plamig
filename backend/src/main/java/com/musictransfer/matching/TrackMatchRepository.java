package com.musictransfer.matching;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TrackMatchRepository extends JpaRepository<TrackMatchEntity, UUID> {
    List<TrackMatchEntity> findByTransferJobIdOrderByPositionIndexAsc(UUID transferJobId);

    Optional<TrackMatchEntity> findByIdAndTransferJobId(UUID id, UUID transferJobId);
}
