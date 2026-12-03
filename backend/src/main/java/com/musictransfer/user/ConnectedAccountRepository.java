package com.musictransfer.user;

import com.musictransfer.integration.common.PlatformType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConnectedAccountRepository extends JpaRepository<ConnectedAccountEntity, UUID> {
    List<ConnectedAccountEntity> findByUserId(UUID userId);

    Optional<ConnectedAccountEntity> findByUserIdAndPlatform(UUID userId, PlatformType platform);

    void deleteByUserIdAndPlatform(UUID userId, PlatformType platform);
}
