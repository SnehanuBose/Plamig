package com.musictransfer.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface OAuthStateRepository extends JpaRepository<OAuthStateEntity, String> {
    void deleteByExpiresAtBefore(Instant cutoff);
}
