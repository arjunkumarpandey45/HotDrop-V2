package com.arjun.hotdrop_backend.controller;

import com.arjun.hotdrop_backend.annotation.RateLimited;
import com.arjun.hotdrop_backend.dto.AdminUserDto;
import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.dto.ApiResponse;
import com.arjun.hotdrop_backend.dto.PagedResponse;
import com.arjun.hotdrop_backend.enums.AdminUserSortBy;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import com.arjun.hotdrop_backend.service.AdminService;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import com.arjun.hotdrop_backend.utils.ResponseHandler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Locale;

@Slf4j
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
@Tag(name = "Admin Management", description = "Admin-only endpoints for platform oversight")
public class AdminController {

    private final AdminService adminService;

    @RateLimited(capacity = 30, refillTokens = 30, refillDurationSeconds = 60)
    @GetMapping("/get-all-users")
    @Operation(summary = "Get paginated, filtered, sorted, and searchable list of all users (Admin only)")
    public ResponseEntity<ApiResponse<PagedResponse<AdminUserDto>>> getAllUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Boolean banned,
            @RequestParam(required = false) Boolean emailVerified,
            @RequestParam(required = false) String authProvider,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate registeredFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate registeredTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lastLoginFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lastLoginTo,
            @RequestParam(required = false) Boolean neverLoggedIn,
            @AuthenticationPrincipal UserDetails userDetails) {

        AdminUserQueryDto query = AdminUserQueryDto.builder()
                .page(page)
                .size(size)
                .sortBy(AdminUserSortBy.fromParam(sortBy))
                .sortDir(parseSortDirection(sortDir))
                .search(search)
                .role(parseRole(role))
                .banned(banned)
                .emailVerified(emailVerified)
                .authProvider(parseAuthProvider(authProvider))
                .location(location)
                .registeredFrom(registeredFrom)
                .registeredTo(registeredTo)
                .lastLoginFrom(lastLoginFrom)
                .lastLoginTo(lastLoginTo)
                .neverLoggedIn(neverLoggedIn)
                .build();

        String adminId = (userDetails != null) ? userDetails.getUsername() : "unknown";
        log.info("Admin {} requesting users page={}, size={}, sortBy={}, sortDir={}, hasSearch={}",
                MaskUtils.maskIdentifier(adminId), page, size, query.getSortBy(), query.getSortDir(),
                search != null && !search.isBlank());

        PagedResponse<AdminUserDto> users = adminService.getAllUsers(query);

        return ResponseHandler.generateResponse(
                HttpStatus.OK,
                "Users fetched successfully",
                users
        );
    }

    @RateLimited(capacity = 30, refillTokens = 30, refillDurationSeconds = 60)
    @GetMapping("/users/stats")
    @Operation(summary = "Get aggregate platform user statistics (Admin only)")
    public ResponseEntity<ApiResponse<AdminUserStatsDto>> getUserStats(
            @AuthenticationPrincipal UserDetails userDetails) {

        String adminId = (userDetails != null) ? userDetails.getUsername() : "unknown";
        log.info("Admin {} requesting user statistics", MaskUtils.maskIdentifier(adminId));

        AdminUserStatsDto stats = adminService.getUserStats();

        return ResponseHandler.generateResponse(
                HttpStatus.OK,
                "User statistics fetched successfully",
                stats
        );
    }

    private Sort.Direction parseSortDirection(String raw) {
        if (raw == null || raw.isBlank()) {
            return Sort.Direction.DESC;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ASC" -> Sort.Direction.ASC;
            case "DESC" -> Sort.Direction.DESC;
            default -> throw new IllegalArgumentException("Unsupported sortDir value: " + raw.trim() + " (expected ASC or DESC)");
        };
    }

    private RoleType parseRole(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        try {
            return RoleType.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported role filter: " + raw.trim() + " (expected USER or ADMIN)");
        }
    }

    private AuthProvider parseAuthProvider(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        try {
            return AuthProvider.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported authProvider filter: " + raw.trim() + " (expected LOCAL, GOOGLE, or GITHUB)");
        }
    }
}
