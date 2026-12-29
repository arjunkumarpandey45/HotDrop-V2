package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.dto.AdminUserDto;
import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.dto.PagedResponse;
import com.arjun.hotdrop_backend.entity.Role;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.enums.AdminUserSortBy;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import com.arjun.hotdrop_backend.mapper.UserMapper;
import com.arjun.hotdrop_backend.repository.AdminUserQueryRepository;
import com.arjun.hotdrop_backend.repository.FollowRepo;
import com.arjun.hotdrop_backend.repository.PostRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import com.arjun.hotdrop_backend.service.impl.AdminServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceImplTest {

    @Mock
    private AdminUserQueryRepository adminUserQueryRepository;
    @Mock
    private UserRepo userRepo;
    @Mock
    private PostRepo postRepo;
    @Mock
    private FollowRepo followRepo;

    private AdminServiceImpl adminService;

    @BeforeEach
    void setUp() {
        adminService = new AdminServiceImpl(
                adminUserQueryRepository,
                userRepo,
                postRepo,
                followRepo,
                new UserMapper()
        );
    }

    @Test
    @DisplayName("getAllUsers should restore query sort order, batch roles & counts, handle null lastLoginAt and zero stats")
    void getAllUsers_ReturnsOrderedUsersWithBatchedStats() {
        UUID user1Id = UUID.randomUUID();
        UUID user2Id = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();

        Role userRole = Role.builder().id(UUID.randomUUID()).roleName(RoleType.USER).build();
        Role adminRole = Role.builder().id(UUID.randomUUID()).roleName(RoleType.ADMIN).build();

        User user1 = User.builder()
                .id(user1Id)
                .firstName("Arjun")
                .lastName("Pandey")
                .hotdropId("arjun_admin")
                .email("arjun@hotdrop.io")
                .password("secret-hash")
                .bio("Platform admin")
                .profileImageUrl("https://res.cloudinary.com/demo/avatar1.jpg")
                .profileImagePublicId("private_public_id")
                .githubUrl("https://github.com/arjun")
                .location("New Delhi, Delhi, India")
                .banned(false)
                .emailVerified(true)
                .authProvider(AuthProvider.LOCAL)
                .roles(Set.of(userRole, adminRole))
                .createdAt(now)
                .updatedAt(now)
                .lastLoginAt(now)
                .build();

        User user2 = User.builder()
                .id(user2Id)
                .firstName("Priya")
                .lastName("Sharma")
                .hotdropId("priya_dev")
                .email("priya@hotdrop.io")
                .password("secret-hash-2")
                .location(null)
                .banned(true)
                .emailVerified(false)
                .authProvider(AuthProvider.GOOGLE)
                .roles(Set.of(userRole))
                .createdAt(now.minusDays(1))
                .updatedAt(now.minusDays(1))
                .lastLoginAt(null)
                .build();

        // Simulate DB returning unordered rows from WHERE id IN (...); service must preserve [user1Id, user2Id] order.
        when(adminUserQueryRepository.findPagedUserIds(any(AdminUserQueryDto.class)))
                .thenReturn(new AdminUserQueryRepository.PagedUserIds(List.of(user1Id, user2Id), 25L));
        when(userRepo.findAllWithRolesByIdIn(List.of(user1Id, user2Id)))
                .thenReturn(List.of(user2, user1));
        when(postRepo.countPostsByUserIds(List.of(user1Id, user2Id)))
                .thenReturn(Collections.singletonList(new Object[]{user1Id, 4L}));
        when(followRepo.countFollowersByUserIds(List.of(user1Id, user2Id)))
                .thenReturn(List.of(new Object[]{user1Id, 12L}, new Object[]{user2Id, 3L}));
        when(followRepo.countFollowingByUserIds(List.of(user1Id, user2Id)))
                .thenReturn(Collections.emptyList());

        PagedResponse<AdminUserDto> result = adminService.getAllUsers(0, 20);

        ArgumentCaptor<AdminUserQueryDto> queryCaptor = ArgumentCaptor.forClass(AdminUserQueryDto.class);
        verify(adminUserQueryRepository).findPagedUserIds(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getSortBy()).isEqualTo(AdminUserSortBy.CREATED_AT);
        assertThat(queryCaptor.getValue().getSortDir()).isEqualTo(Sort.Direction.DESC);

        assertThat(result.getPageNumber()).isEqualTo(0);
        assertThat(result.getPageSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isEqualTo(25L);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.isLastPage()).isFalse();
        assertThat(result.getContent()).hasSize(2);

        AdminUserDto dto1 = result.getContent().get(0);
        assertThat(dto1.getId()).isEqualTo(user1Id);
        assertThat(dto1.getRoles()).containsExactlyInAnyOrder("USER", "ADMIN");
        assertThat(dto1.getPostCount()).isEqualTo(4L);
        assertThat(dto1.getFollowerCount()).isEqualTo(12L);
        assertThat(dto1.getFollowingCount()).isEqualTo(0L);
        assertThat(dto1.getLastLoginAt()).isEqualTo(now);

        AdminUserDto dto2 = result.getContent().get(1);
        assertThat(dto2.getId()).isEqualTo(user2Id);
        assertThat(dto2.getLocation()).isEqualTo("India");
        assertThat(dto2.getLastLoginAt()).isNull();
        assertThat(dto2.getPostCount()).isEqualTo(0L);
        assertThat(dto2.getFollowerCount()).isEqualTo(3L);
        assertThat(dto2.getFollowingCount()).isEqualTo(0L);
    }

    @Test
    @DisplayName("getAllUsers should normalize blank search/location and preserve simultaneous filters")
    void getAllUsers_NormalizesSearchAndFilters() {
        AdminUserQueryDto raw = AdminUserQueryDto.builder()
                .page(1)
                .size(10)
                .sortBy(AdminUserSortBy.POST_COUNT)
                .sortDir(Sort.Direction.DESC)
                .search("   arjun   ")
                .location("   ")
                .role(RoleType.ADMIN)
                .banned(false)
                .emailVerified(true)
                .authProvider(AuthProvider.GITHUB)
                .registeredFrom(LocalDate.of(2026, 1, 1))
                .registeredTo(LocalDate.of(2026, 12, 31))
                .neverLoggedIn(true)
                .build();

        when(adminUserQueryRepository.findPagedUserIds(any(AdminUserQueryDto.class)))
                .thenReturn(new AdminUserQueryRepository.PagedUserIds(Collections.emptyList(), 10L));

        PagedResponse<AdminUserDto> result = adminService.getAllUsers(raw);

        ArgumentCaptor<AdminUserQueryDto> captor = ArgumentCaptor.forClass(AdminUserQueryDto.class);
        verify(adminUserQueryRepository).findPagedUserIds(captor.capture());
        AdminUserQueryDto passed = captor.getValue();
        assertThat(passed.getSearch()).isEqualTo("arjun");
        assertThat(passed.getLocation()).isNull();
        assertThat(passed.getRole()).isEqualTo(RoleType.ADMIN);
        assertThat(passed.getAuthProvider()).isEqualTo(AuthProvider.GITHUB);
        assertThat(passed.getNeverLoggedIn()).isTrue();
        assertThat(result.getTotalPages()).isEqualTo(1);
        assertThat(result.isLastPage()).isTrue();
        verifyNoInteractions(userRepo, postRepo, followRepo);
    }

    @Test
    @DisplayName("getAllUsers should skip user and batch count queries when page is empty")
    void getAllUsers_EmptyPage_SkipsBatchQueries() {
        when(adminUserQueryRepository.findPagedUserIds(any(AdminUserQueryDto.class)))
                .thenReturn(new AdminUserQueryRepository.PagedUserIds(Collections.emptyList(), 0L));

        PagedResponse<AdminUserDto> result = adminService.getAllUsers(3, 20);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
        assertThat(result.isLastPage()).isTrue();
        verifyNoInteractions(userRepo, postRepo, followRepo);
    }

    @Test
    @DisplayName("getAllUsers should reject invalid pagination, search length, location length, and date ranges")
    void getAllUsers_InvalidInputs_ThrowsException() {
        assertThatThrownBy(() -> adminService.getAllUsers(-1, 20))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Page index must not be negative");

        assertThatThrownBy(() -> adminService.getAllUsers(0, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Page size must be between 1 and 100");

        assertThatThrownBy(() -> adminService.getAllUsers(0, 101))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Page size must be between 1 and 100");

        assertThatThrownBy(() -> adminService.getAllUsers(AdminUserQueryDto.builder()
                .search("a".repeat(101)).build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("100 characters");

        assertThatThrownBy(() -> adminService.getAllUsers(AdminUserQueryDto.builder()
                .location("a".repeat(151)).build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("150 characters");

        assertThatThrownBy(() -> adminService.getAllUsers(AdminUserQueryDto.builder()
                .registeredFrom(LocalDate.of(2026, 5, 10))
                .registeredTo(LocalDate.of(2026, 5, 1))
                .build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("registeredFrom");

        assertThatThrownBy(() -> adminService.getAllUsers(AdminUserQueryDto.builder()
                .lastLoginFrom(LocalDate.of(2026, 6, 10))
                .lastLoginTo(LocalDate.of(2026, 6, 1))
                .build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lastLoginFrom");

        verifyNoInteractions(adminUserQueryRepository, userRepo, postRepo, followRepo);
    }

    @Test
    @DisplayName("getUserStats should return aggregate stats from query repository")
    void getUserStats_ReturnsStats() {
        AdminUserStatsDto expected = AdminUserStatsDto.builder()
                .totalUsers(42)
                .activeUsers(40)
                .bannedUsers(2)
                .adminUsers(1)
                .emailVerifiedUsers(35)
                .neverLoggedInUsers(5)
                .build();
        when(adminUserQueryRepository.fetchUserStats()).thenReturn(expected);

        AdminUserStatsDto result = adminService.getUserStats();

        assertThat(result).isEqualTo(expected);
        verify(adminUserQueryRepository).fetchUserStats();
    }

    @Test
    @DisplayName("getAllUsers should forward banned=true, banned=false, and banned=null accurately with search, sort, and pagination")
    void getAllUsers_BanStatusFiltering_AllModes() {
        UUID bannedId = UUID.randomUUID();
        UUID unbannedId = UUID.randomUUID();

        User bannedUser = User.builder()
                .id(bannedId)
                .firstName("Banned")
                .lastName("User")
                .hotdropId("banned_dev")
                .email("banned@hotdrop.io")
                .banned(true)
                .authProvider(AuthProvider.LOCAL)
                .roles(Set.of())
                .build();
        User unbannedUser = User.builder()
                .id(unbannedId)
                .firstName("Active")
                .lastName("User")
                .hotdropId("active_dev")
                .email("active@hotdrop.io")
                .banned(false)
                .authProvider(AuthProvider.LOCAL)
                .roles(Set.of())
                .build();

        AdminUserQueryDto bannedQuery = AdminUserQueryDto.builder()
                .page(0).size(10).sortBy(AdminUserSortBy.EMAIL).sortDir(Sort.Direction.ASC)
                .search("dev").banned(true).build();
        when(adminUserQueryRepository.findPagedUserIds(bannedQuery))
                .thenReturn(new AdminUserQueryRepository.PagedUserIds(List.of(bannedId), 1L));
        when(userRepo.findAllWithRolesByIdIn(List.of(bannedId))).thenReturn(List.of(bannedUser));
        when(postRepo.countPostsByUserIds(List.of(bannedId))).thenReturn(Collections.emptyList());
        when(followRepo.countFollowersByUserIds(List.of(bannedId))).thenReturn(Collections.emptyList());
        when(followRepo.countFollowingByUserIds(List.of(bannedId))).thenReturn(Collections.emptyList());

        PagedResponse<AdminUserDto> bannedRes = adminService.getAllUsers(bannedQuery);
        assertThat(bannedRes.getContent()).extracting(AdminUserDto::isBanned).containsOnly(true);

        AdminUserQueryDto unbannedQuery = AdminUserQueryDto.builder()
                .page(0).size(10).banned(false).build();
        when(adminUserQueryRepository.findPagedUserIds(unbannedQuery))
                .thenReturn(new AdminUserQueryRepository.PagedUserIds(List.of(unbannedId), 1L));
        when(userRepo.findAllWithRolesByIdIn(List.of(unbannedId))).thenReturn(List.of(unbannedUser));
        when(postRepo.countPostsByUserIds(List.of(unbannedId))).thenReturn(Collections.emptyList());
        when(followRepo.countFollowersByUserIds(List.of(unbannedId))).thenReturn(Collections.emptyList());
        when(followRepo.countFollowingByUserIds(List.of(unbannedId))).thenReturn(Collections.emptyList());

        PagedResponse<AdminUserDto> unbannedRes = adminService.getAllUsers(unbannedQuery);
        assertThat(unbannedRes.getContent()).extracting(AdminUserDto::isBanned).containsOnly(false);

        AdminUserQueryDto allQuery = AdminUserQueryDto.builder()
                .page(0).size(10).banned(null).build();
        when(adminUserQueryRepository.findPagedUserIds(allQuery))
                .thenReturn(new AdminUserQueryRepository.PagedUserIds(List.of(bannedId, unbannedId), 2L));
        when(userRepo.findAllWithRolesByIdIn(List.of(bannedId, unbannedId))).thenReturn(List.of(bannedUser, unbannedUser));
        when(postRepo.countPostsByUserIds(List.of(bannedId, unbannedId))).thenReturn(Collections.emptyList());
        when(followRepo.countFollowersByUserIds(List.of(bannedId, unbannedId))).thenReturn(Collections.emptyList());
        when(followRepo.countFollowingByUserIds(List.of(bannedId, unbannedId))).thenReturn(Collections.emptyList());

        PagedResponse<AdminUserDto> allRes = adminService.getAllUsers(allQuery);
        assertThat(allRes.getContent()).extracting(AdminUserDto::isBanned).containsExactly(true, false);
    }
}
