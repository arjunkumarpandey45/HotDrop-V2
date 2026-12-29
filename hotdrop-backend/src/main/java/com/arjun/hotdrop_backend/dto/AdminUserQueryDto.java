package com.arjun.hotdrop_backend.dto;

import com.arjun.hotdrop_backend.enums.AdminUserSortBy;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminUserQueryDto {

    @Builder.Default
    private int page = 0;

    @Builder.Default
    private int size = 20;

    @Builder.Default
    private AdminUserSortBy sortBy = AdminUserSortBy.CREATED_AT;

    @Builder.Default
    private Sort.Direction sortDir = Sort.Direction.DESC;

    private String search;
    private RoleType role;
    private Boolean banned;
    private Boolean emailVerified;
    private AuthProvider authProvider;
    private String location;
    private LocalDate registeredFrom;
    private LocalDate registeredTo;
    private LocalDate lastLoginFrom;
    private LocalDate lastLoginTo;
    private Boolean neverLoggedIn;

    public static AdminUserQueryDto defaults(int page, int size) {
        return AdminUserQueryDto.builder()
                .page(page)
                .size(size)
                .sortBy(AdminUserSortBy.CREATED_AT)
                .sortDir(Sort.Direction.DESC)
                .build();
    }
}
