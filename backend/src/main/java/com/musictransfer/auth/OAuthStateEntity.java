package com.musictransfer.auth;

import com.musictransfer.integration.common.PlatformType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Single-use cryptographic OAuth state token stored server-side to mitigate CSRF attacks.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "oauth_states")
public class OAuthStateEntity {

    @Id
    @Column(name = "state", nullable = false, length = 128)
    private String state;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false, length = 32)
    private PlatformType platform;

    @Column(name = "redirect_after", length = 512)
    private String redirectAfter;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
}
