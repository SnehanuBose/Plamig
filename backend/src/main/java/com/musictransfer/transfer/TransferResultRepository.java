package com.musictransfer.transfer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferResultRepository extends JpaRepository<TransferResultEntity, UUID> {
    List<TransferResultEntity> findByTransferJobIdOrderByPositionIndexAsc(UUID transferJobId);

    Optional<TransferResultEntity> findByTrackMatchId(UUID trackMatchId);
}
