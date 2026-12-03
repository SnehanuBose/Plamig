package com.musictransfer.transfer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferJobRepository extends JpaRepository<TransferJobEntity, UUID> {
    Optional<TransferJobEntity> findByIdAndUserId(UUID id, UUID userId);

    List<TransferJobEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
