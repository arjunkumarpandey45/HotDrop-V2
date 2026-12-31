package com.arjun.hotdrop_backend.entity;

import com.arjun.hotdrop_backend.config.TimeConfig;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@ToString(exclude = "password")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 50)
    private String firstName;

    @Column(nullable = false, length = 50)
    private String lastName;

    @Column(nullable = false, unique = true, length = 30)
    private String hotdropId;

    @Email
    @NotBlank
    @Column(nullable = false, unique = true, length = 100)
    private String email;

    @Column(nullable = true)
    private String password;

    @Column(length = 250)
    private String bio;

    @Column(length = 255)
    private String profileImageUrl;
    @Column(length = 255)
private  String profileImagePublicId;
    @Column(length = 255)
    private String githubUrl;

    @Column(length = 255)
    private String linkedinUrl;

    @Column(length = 255)
    private String leetcodeUrl;

    @Column(length = 255)
    private String portfolioUrl;

    @Column(length = 150)
    @Builder.Default
    private String location = "India";

    @Column(nullable = false)
    private boolean banned = false;

    @Column(nullable = false)
    private boolean emailVerified = false;


    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuthProvider authProvider = AuthProvider.LOCAL;

    @Column(updatable = false, nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    private LocalDateTime lastLoginAt;

    @PrePersist
    public void prePersist() {
        LocalDateTime nowIst = TimeConfig.nowIst();
        this.createdAt = nowIst;
        this.updatedAt = nowIst;
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = TimeConfig.nowIst();
    }

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Builder.Default
    private Set<Role> roles = new HashSet<>();

}