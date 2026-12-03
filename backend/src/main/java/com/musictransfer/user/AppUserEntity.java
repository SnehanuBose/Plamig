package com.musictransfer.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Application user identity owning connected streaming accounts and transfer jobs.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "app_users")
public class AppUserEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "username", nullable = false, length = 120)
    private String username;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (username == null || username.isBlank()) {
            username = "listener";
        }
    }
}
