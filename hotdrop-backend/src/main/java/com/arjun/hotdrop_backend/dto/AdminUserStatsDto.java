package com.arjun.hotdrop_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminUserStatsDto {
    private long totalUsers;
    private long activeUsers;
    private long bannedUsers;
    private long adminUsers;
    private long emailVerifiedUsers;
    private long neverLoggedInUsers;
}
