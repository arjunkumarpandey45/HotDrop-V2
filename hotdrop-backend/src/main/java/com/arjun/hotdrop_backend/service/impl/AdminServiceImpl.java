package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.dto.AdminUserDto;
import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.dto.PagedResponse;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.enums.AdminUserSortBy;
import com.arjun.hotdrop_backend.mapper.UserMapper;
import com.arjun.hotdrop_backend.repository.AdminUserQueryRepository;
import com.arjun.hotdrop_backend.repository.FollowRepo;
import com.arjun.hotdrop_backend.repository.PostRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.AdminService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminServiceImpl implements AdminService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_SEARCH_LENGTH = 100;
    private static final int MAX_LOCATION_LENGTH = 150;

    private final AdminUserQueryRepository adminUserQueryRepository;
    private final UserRepo userRepo;
    private final PostRepo postRepo;
    private final FollowRepo followRepo;
    private final UserMapper userMapper;

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<AdminUserDto> getAllUsers(int page, int size) {
        return getAllUsers(AdminUserQueryDto.defaults(page, size));
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<AdminUserDto> getAllUsers(AdminUserQueryDto rawQuery) {
        AdminUserQueryDto query = validateAndNormalizeQuery(rawQuery);

        AdminUserQueryRepository.PagedUserIds pagedIds = adminUserQueryRepository.findPagedUserIds(query);
        List<UUID> userIds = pagedIds.ids();
        long totalElements = pagedIds.totalElements();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / query.getSize());
        boolean isLastPage = totalPages == 0 || query.getPage() >= totalPages - 1;

        if (userIds.isEmpty()) {
            log.info("Admin fetched users page {} (size {}): 0 of {} total users (sort={} {})",
                    query.getPage(), query.getSize(), totalElements, query.getSortBy(), query.getSortDir());
            return PagedResponse.<AdminUserDto>builder()
                    .content(Collections.emptyList())
                    .pageNumber(query.getPage())
                    .pageSize(query.getSize())
                    .totalElements(totalElements)
                    .totalPages(totalPages)
                    .isLastPage(isLastPage)
                    .build();
        }

        // Load users + roles in a single query via EntityGraph, then restore exact page sort order.
        List<User> fetchedUsers = userRepo.findAllWithRolesByIdIn(userIds);
        Map<UUID, User> usersById = new HashMap<>(fetchedUsers.size());
        for (User user : fetchedUsers) {
            usersById.put(user.getId(), user);
        }

        List<User> orderedUsers = new ArrayList<>(userIds.size());
        for (UUID id : userIds) {
            User user = usersById.get(id);
            if (user != null) {
                orderedUsers.add(user);
            }
        }

        Map<UUID, Long> postCounts = toCountMap(postRepo.countPostsByUserIds(userIds));
        Map<UUID, Long> followerCounts = toCountMap(followRepo.countFollowersByUserIds(userIds));
        Map<UUID, Long> followingCounts = toCountMap(followRepo.countFollowingByUserIds(userIds));

        List<AdminUserDto> dtoList = orderedUsers.stream()
                .map(user -> userMapper.toAdminUserDto(
                        user,
                        postCounts.getOrDefault(user.getId(), 0L),
                        followerCounts.getOrDefault(user.getId(), 0L),
                        followingCounts.getOrDefault(user.getId(), 0L)
                ))
                .toList();

        log.info("Admin fetched users page {} (size {}): {} of {} total users (sort={} {})",
                query.getPage(), query.getSize(), dtoList.size(), totalElements, query.getSortBy(), query.getSortDir());

        return PagedResponse.<AdminUserDto>builder()
                .content(dtoList)
                .pageNumber(query.getPage())
                .pageSize(query.getSize())
                .totalElements(totalElements)
                .totalPages(totalPages)
                .isLastPage(isLastPage)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserStatsDto getUserStats() {
        AdminUserStatsDto stats = adminUserQueryRepository.fetchUserStats();
        log.info("Admin fetched user stats: total={}, active={}, banned={}, admins={}, verified={}",
                stats.getTotalUsers(), stats.getActiveUsers(), stats.getBannedUsers(),
                stats.getAdminUsers(), stats.getEmailVerifiedUsers());
        return stats;
    }

    private AdminUserQueryDto validateAndNormalizeQuery(AdminUserQueryDto raw) {
        if (raw == null) {
            return AdminUserQueryDto.defaults(0, 20);
        }
        if (raw.getPage() < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (raw.getSize() < 1 || raw.getSize() > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        String normalizedSearch = normalizeOptionalText(raw.getSearch(), MAX_SEARCH_LENGTH, "Search query");
        String normalizedLocation = normalizeOptionalText(raw.getLocation(), MAX_LOCATION_LENGTH, "Location filter");

        if (raw.getRegisteredFrom() != null && raw.getRegisteredTo() != null
                && raw.getRegisteredFrom().isAfter(raw.getRegisteredTo())) {
            throw new IllegalArgumentException("registeredFrom must not be after registeredTo");
        }
        if (raw.getLastLoginFrom() != null && raw.getLastLoginTo() != null
                && raw.getLastLoginFrom().isAfter(raw.getLastLoginTo())) {
            throw new IllegalArgumentException("lastLoginFrom must not be after lastLoginTo");
        }

        return AdminUserQueryDto.builder()
                .page(raw.getPage())
                .size(raw.getSize())
                .sortBy(raw.getSortBy() != null ? raw.getSortBy() : AdminUserSortBy.CREATED_AT)
                .sortDir(raw.getSortDir() != null ? raw.getSortDir() : Sort.Direction.DESC)
                .search(normalizedSearch)
                .role(raw.getRole())
                .banned(raw.getBanned())
                .emailVerified(raw.getEmailVerified())
                .authProvider(raw.getAuthProvider())
                .location(normalizedLocation)
                .registeredFrom(raw.getRegisteredFrom())
                .registeredTo(raw.getRegisteredTo())
                .lastLoginFrom(raw.getLastLoginFrom())
                .lastLoginTo(raw.getLastLoginTo())
                .neverLoggedIn(raw.getNeverLoggedIn())
                .build();
    }

    private String normalizeOptionalText(String value, int maxLength, String fieldName) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(fieldName + " cannot exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    private Map<UUID, Long> toCountMap(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, Long> map = new HashMap<>(rows.size());
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] instanceof UUID id && row[1] instanceof Number count) {
                map.put(id, count.longValue());
            }
        }
        return map;
    }
}
