package com.arjun.hotdrop_backend.entity;

import com.arjun.hotdrop_backend.config.TimeConfig;
import com.arjun.hotdrop_backend.enums.NotificationType;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type;

    private String message;

    private UUID referenceId;

    @Builder.Default
    private boolean isRead = false;

    @Builder.Default
    private boolean dismissed = false;

    @Builder.Default
    private LocalDateTime createdAt = TimeConfig.nowIst();

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = TimeConfig.nowIst();
        }
    }
}