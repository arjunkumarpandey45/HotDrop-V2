package com.arjun.hotdrop_backend.dto;

import com.arjun.hotdrop_backend.enums.AuthProvider;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminUserDto {
    private UUID id;
    private String firstName;
    private String lastName;
    private String hotdropId;
    private String email;
    private String bio;
    private String profileImageUrl;
    private String githubUrl;
    private String linkedinUrl;
    private String leetcodeUrl;
    private String portfolioUrl;
    private String location;
    private boolean banned;
    private boolean emailVerified;
    private AuthProvider authProvider;
    private Set<String> roles;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime lastLoginAt;
    private long postCount;
    private long followerCount;
    private long followingCount;
}
