package com.arjun.hotdrop_backend.entity;

import com.arjun.hotdrop_backend.config.TimeConfig;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_tokens")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = {"token", "tokenHash", "user"})
public class RefreshToken {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Convert(converter = TimeConfig.IstInstantConverter.class)
    @Column(nullable = false, name = "expiry_date")
    private Instant expiryDate;

    @Column(name = "used_at")
    private Instant usedAt;

    @Builder.Default
    @Column(nullable = false)
    private boolean revoked = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Raw opaque token returned to the caller solely for setting the HttpOnly cookie.
     * Never persisted to the database.
     */
    @Transient
    private String token;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", referencedColumnName = "id", nullable = false)
    private User user;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.familyId == null) {
            this.familyId = UUID.randomUUID();
        }
    }
}
