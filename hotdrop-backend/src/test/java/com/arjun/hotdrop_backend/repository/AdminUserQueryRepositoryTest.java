package com.arjun.hotdrop_backend.repository;

import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.enums.AdminUserSortBy;
import com.arjun.hotdrop_backend.enums.AuthProvider;
import com.arjun.hotdrop_backend.enums.RoleType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserQueryRepositoryTest {

    @Mock
    private EntityManager entityManager;

    private AdminUserQueryRepository repository;

    @BeforeEach
    void setUp() {
        repository = new AdminUserQueryRepository(entityManager);
    }

    @ParameterizedTest
    @EnumSource(AdminUserSortBy.class)
    @DisplayName("buildQuery should generate valid ORDER BY with deterministic u.id ASC tie-breaker for every sortBy")
    void buildQuery_AllSortOptions_HaveDeterministicSecondarySort(AdminUserSortBy sortBy) {
        for (Sort.Direction dir : Sort.Direction.values()) {
            AdminUserQueryDto dto = AdminUserQueryDto.builder()
                    .page(0)
                    .size(20)
                    .sortBy(sortBy)
                    .sortDir(dir)
                    .build();

            AdminUserQueryRepository.BuiltQuery built = repository.buildQuery(dto);
            assertThat(built.idSql()).endsWith("u.id ASC LIMIT :limit OFFSET :offset");
            assertThat(built.countSql()).doesNotContain("LEFT JOIN");

            if (sortBy == AdminUserSortBy.POST_COUNT
                    || sortBy == AdminUserSortBy.FOLLOWER_COUNT
                    || sortBy == AdminUserSortBy.FOLLOWING_COUNT) {
                assertThat(built.idSql()).contains("LEFT JOIN");
                assertThat(built.idSql()).contains("COALESCE(");
            } else {
                assertThat(built.idSql()).doesNotContain("LEFT JOIN");
            }
        }
    }

    @Test
    @DisplayName("buildQuery should handle NULL lastLoginAt properly for LAST_LOGIN_AT and NEVER_LOGGED_IN sorts")
    void buildQuery_LastLoginAndNeverLoggedIn_NullHandling() {
        var recentLogin = repository.buildQuery(AdminUserQueryDto.builder()
                .sortBy(AdminUserSortBy.LAST_LOGIN_AT)
                .sortDir(Sort.Direction.DESC)
                .build());
        assertThat(recentLogin.idSql()).contains("ORDER BY u.last_login_at DESC NULLS LAST, u.id ASC");

        var oldestLogin = repository.buildQuery(AdminUserQueryDto.builder()
                .sortBy(AdminUserSortBy.LAST_LOGIN_AT)
                .sortDir(Sort.Direction.ASC)
                .build());
        assertThat(oldestLogin.idSql()).contains("ORDER BY u.last_login_at ASC NULLS LAST, u.id ASC");

        var neverLoggedInFirst = repository.buildQuery(AdminUserQueryDto.builder()
                .sortBy(AdminUserSortBy.NEVER_LOGGED_IN)
                .sortDir(Sort.Direction.ASC)
                .build());
        assertThat(neverLoggedInFirst.idSql())
                .contains("CASE WHEN u.last_login_at IS NULL THEN 0 ELSE 1 END ASC")
                .contains("u.last_login_at DESC NULLS LAST");
    }

    @Test
    @DisplayName("buildQuery should combine all filters safely using bound parameters, EXISTS for role, and single-char LIKE escape")
    void buildQuery_AllFiltersAndSearch_ParameterizedAndSafe() {
        String maliciousSearch = "  arjun' OR 1=1; -- 100%_\\test  ";
        AdminUserQueryDto dto = AdminUserQueryDto.builder()
                .page(1)
                .size(50)
                .sortBy(AdminUserSortBy.FULL_NAME)
                .sortDir(Sort.Direction.ASC)
                .search(maliciousSearch)
                .role(RoleType.ADMIN)
                .banned(false)
                .emailVerified(true)
                .authProvider(AuthProvider.GOOGLE)
                .location("India_North%")
                .registeredFrom(LocalDate.of(2026, 1, 1))
                .registeredTo(LocalDate.of(2026, 12, 31))
                .lastLoginFrom(LocalDate.of(2026, 6, 1))
                .lastLoginTo(LocalDate.of(2026, 6, 30))
                .neverLoggedIn(false)
                .build();

        AdminUserQueryRepository.BuiltQuery built = repository.buildQuery(dto);

        assertThat(built.idSql()).doesNotContain("OR 1=1");
        assertThat(built.idSql()).doesNotContain("India_North");
        // PostgreSQL requires single-character escape string: ESCAPE '\'
        assertThat(built.idSql()).contains("ESCAPE '\\'");
        assertThat(built.idSql()).doesNotContain("ESCAPE '\\\\'");
        assertThat(built.idSql()).contains("EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id");
        assertThat(built.idSql()).contains("u.last_login_at IS NOT NULL");
        assertThat(built.idSql()).contains("LOWER(BTRIM(CONCAT(COALESCE(u.first_name, ''), ' ', COALESCE(u.last_name, ''))))");
        assertThat(built.idSql()).contains("COALESCE(NULLIF(BTRIM(u.location), ''), 'India')");

        assertThat(built.parameters().get("searchPattern"))
                .isEqualTo("%arjun' OR 1=1; -- 100\\%\\_\\\\test%");
        assertThat(built.parameters().get("locationPattern")).isEqualTo("%India\\_North\\%%");
        assertThat(built.parameters().get("roleName")).isEqualTo("ADMIN");
        assertThat(built.parameters().get("banned")).isEqualTo(false);
        assertThat(built.parameters().get("emailVerified")).isEqualTo(true);
        assertThat(built.parameters().get("authProvider")).isEqualTo("GOOGLE");
        assertThat(built.parameters().get("registeredFromStart"))
                .isEqualTo(LocalDate.of(2026, 1, 1).atStartOfDay());
        assertThat(built.parameters().get("registeredToEnd"))
                .isEqualTo(LocalDate.of(2027, 1, 1).atStartOfDay());
        assertThat(built.parameters().get("lastLoginFromStart"))
                .isEqualTo(LocalDate.of(2026, 6, 1).atStartOfDay());
        assertThat(built.parameters().get("lastLoginToEnd"))
                .isEqualTo(LocalDate.of(2026, 7, 1).atStartOfDay());
    }

    @Test
    @DisplayName("findPagedUserIds should skip COUNT(*) query when page 0 contains fewer items than page size")
    void findPagedUserIds_Page0Partial_SkipsCountQuery() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        Query idQuery = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(idQuery);
        when(idQuery.getResultList()).thenReturn(List.of(id1, id2));

        var result = repository.findPagedUserIds(AdminUserQueryDto.defaults(0, 20));

        assertThat(result.ids()).containsExactly(id1, id2);
        assertThat(result.totalElements()).isEqualTo(2L);
        verify(idQuery).setParameter("limit", 20);
        verify(idQuery).setParameter("offset", 0L);
        verify(idQuery, never()).getSingleResult();
    }

    @Test
    @DisplayName("findPagedUserIds should run COUNT(*) query when page 0 is full or page > 0")
    void findPagedUserIds_PageBeyondZero_RunsCountQuery() {
        UUID id1 = UUID.randomUUID();
        Query idQuery = mock(Query.class);
        Query countQuery = mock(Query.class);

        when(entityManager.createNativeQuery(anyString()))
                .thenReturn(idQuery)
                .thenReturn(countQuery);
        when(idQuery.getResultList()).thenReturn(List.of(id1));
        when(countQuery.getSingleResult()).thenReturn(BigInteger.valueOf(21));

        var result = repository.findPagedUserIds(AdminUserQueryDto.defaults(1, 20));

        assertThat(result.ids()).containsExactly(id1);
        assertThat(result.totalElements()).isEqualTo(21L);
        verify(idQuery).setParameter("limit", 20);
        verify(idQuery).setParameter("offset", 20L);
        verify(countQuery).getSingleResult();
    }

    @Test
    @DisplayName("fetchUserStats should map PostgreSQL aggregate counts accurately")
    void fetchUserStats_MapsCountsCorrectly() {
        Query statsQuery = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(statsQuery);
        lenient().when(statsQuery.getSingleResult()).thenReturn(new Object[]{100L, 92L, 8L, 3L, 85L, 14L});

        AdminUserStatsDto stats = repository.fetchUserStats();

        assertThat(stats.getTotalUsers()).isEqualTo(100L);
        assertThat(stats.getActiveUsers()).isEqualTo(92L);
        assertThat(stats.getBannedUsers()).isEqualTo(8L);
        assertThat(stats.getAdminUsers()).isEqualTo(3L);
        assertThat(stats.getEmailVerifiedUsers()).isEqualTo(85L);
        assertThat(stats.getNeverLoggedInUsers()).isEqualTo(14L);
    }

    @Test
    @DisplayName("buildQuery should filter banned=true, banned=false, and omit predicate for All Users (null)")
    void buildQuery_BanStatusFilter_AllThreeModes() {
        var bannedOnly = repository.buildQuery(AdminUserQueryDto.builder()
                .page(0)
                .size(20)
                .sortBy(AdminUserSortBy.CREATED_AT)
                .sortDir(Sort.Direction.DESC)
                .search("dev")
                .banned(true)
                .build());
        assertThat(bannedOnly.idSql())
                .contains("u.banned = :banned")
                .doesNotContain("LEFT JOIN")
                .endsWith("u.id ASC LIMIT :limit OFFSET :offset");
        assertThat(bannedOnly.countSql()).contains("u.banned = :banned");
        assertThat(bannedOnly.parameters().get("banned")).isEqualTo(true);

        var unbannedOnly = repository.buildQuery(AdminUserQueryDto.builder()
                .page(0)
                .size(20)
                .sortBy(AdminUserSortBy.EMAIL)
                .sortDir(Sort.Direction.ASC)
                .banned(false)
                .build());
        assertThat(unbannedOnly.idSql()).contains("u.banned = :banned");
        assertThat(unbannedOnly.countSql()).contains("u.banned = :banned");
        assertThat(unbannedOnly.parameters().get("banned")).isEqualTo(false);

        var allUsers = repository.buildQuery(AdminUserQueryDto.builder()
                .page(0)
                .size(20)
                .banned(null)
                .build());
        assertThat(allUsers.idSql()).doesNotContain("u.banned = :banned");
        assertThat(allUsers.countSql()).doesNotContain("u.banned = :banned");
        assertThat(allUsers.parameters()).doesNotContainKey("banned");
    }

    @ParameterizedTest
    @EnumSource(value = AdminUserSortBy.class, names = {"POST_COUNT", "FOLLOWER_COUNT", "FOLLOWING_COUNT"})
    @DisplayName("Filtered engagement sorts should use single-reference MATERIALIZED CTE + LEFT JOIN + GROUP BY fu.id")
    void buildQuery_FilteredEngagementSorts_UseFilterFirstCteJoin(AdminUserSortBy sortBy) {
        String expectedJoinAndOrder = switch (sortBy) {
            case POST_COUNT -> "LEFT JOIN posts p ON p.user_id = fu.id GROUP BY fu.id ORDER BY COUNT(p.user_id) ";
            case FOLLOWER_COUNT -> "LEFT JOIN follows f ON f.following_id = fu.id GROUP BY fu.id ORDER BY COUNT(f.following_id) ";
            case FOLLOWING_COUNT -> "LEFT JOIN follows f ON f.follower_id = fu.id GROUP BY fu.id ORDER BY COUNT(f.follower_id) ";
            default -> throw new IllegalStateException("Unexpected: " + sortBy);
        };

        for (Sort.Direction dir : Sort.Direction.values()) {
            AdminUserQueryDto dto = AdminUserQueryDto.builder()
                    .page(1)
                    .size(20)
                    .sortBy(sortBy)
                    .sortDir(dir)
                    .banned(true)
                    .role(RoleType.USER)
                    .emailVerified(false)
                    .authProvider(AuthProvider.LOCAL)
                    .search("arjun%_")
                    .location("Mumbai")
                    .registeredFrom(LocalDate.of(2026, 1, 1))
                    .registeredTo(LocalDate.of(2026, 12, 31))
                    .neverLoggedIn(true)
                    .build();

            AdminUserQueryRepository.BuiltQuery built = repository.buildQuery(dto);

            assertThat(built.idSql())
                    .startsWith("WITH filtered_users AS MATERIALIZED (SELECT u.id FROM users u  WHERE ")
                    .contains(expectedJoinAndOrder + dir.name() + ", fu.id ASC LIMIT :limit OFFSET :offset")
                    .doesNotContain("IN (SELECT id FROM filtered_users)")
                    .doesNotContain("GROUP BY p.user_id")
                    .doesNotContain("GROUP BY f.following_id")
                    .doesNotContain("GROUP BY f.follower_id");

            String cteSection = built.idSql().substring(0, built.idSql().indexOf("SELECT fu.id"));
            assertThat(cteSection)
                    .contains("u.banned = :banned")
                    .contains("EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id")
                    .contains("u.email_verified = :emailVerified")
                    .contains("u.auth_provider = :authProvider")
                    .contains("u.last_login_at IS NULL")
                    .contains("ESCAPE '\\'");

            assertThat(built.parameters().get("banned")).isEqualTo(true);
            assertThat(built.parameters().get("roleName")).isEqualTo("USER");
            assertThat(built.parameters().get("searchPattern")).isEqualTo("%arjun\\%\\_%");
            assertThat(built.parameters().get("locationPattern")).isEqualTo("%Mumbai%");

            assertThat(built.countSql())
                    .startsWith("SELECT COUNT(*) FROM users u ")
                    .doesNotContain("filtered_users")
                    .doesNotContain("LEFT JOIN")
                    .doesNotContain("GROUP BY");
        }
    }

    @ParameterizedTest
    @EnumSource(value = AdminUserSortBy.class, names = {"POST_COUNT", "FOLLOWER_COUNT", "FOLLOWING_COUNT"})
    @DisplayName("Unfiltered engagement sorts should retain direct grouped LEFT JOIN without MATERIALIZED CTE")
    void buildQuery_UnfilteredEngagementSorts_RetainDirectQuery(AdminUserSortBy sortBy) {
        for (Sort.Direction dir : Sort.Direction.values()) {
            AdminUserQueryDto dto = AdminUserQueryDto.builder()
                    .page(0)
                    .size(20)
                    .sortBy(sortBy)
                    .sortDir(dir)
                    .build();

            AdminUserQueryRepository.BuiltQuery built = repository.buildQuery(dto);

            assertThat(built.idSql())
                    .startsWith("SELECT u.id FROM users u LEFT JOIN (")
                    .doesNotContain("filtered_users")
                    .doesNotContain("MATERIALIZED")
                    .contains("COALESCE(")
                    .endsWith(dir.name() + ", u.id ASC LIMIT :limit OFFSET :offset");
            assertThat(built.countSql())
                    .doesNotContain("filtered_users")
                    .doesNotContain("LEFT JOIN");
        }
    }

    @Test
    @DisplayName("Non-engagement sort with filters should not introduce CTE or engagement joins")
    void buildQuery_FilteredNonEngagementSort_NoCteOrJoin() {
        AdminUserQueryRepository.BuiltQuery built = repository.buildQuery(AdminUserQueryDto.builder()
                .sortBy(AdminUserSortBy.CREATED_AT)
                .sortDir(Sort.Direction.DESC)
                .banned(true)
                .build());

        assertThat(built.idSql())
                .startsWith("SELECT u.id FROM users u  WHERE u.banned = :banned")
                .doesNotContain("filtered_users")
                .doesNotContain("LEFT JOIN")
                .endsWith("ORDER BY u.created_at DESC, u.id ASC LIMIT :limit OFFSET :offset");
    }
}
