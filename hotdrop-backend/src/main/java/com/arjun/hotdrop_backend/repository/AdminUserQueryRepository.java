package com.arjun.hotdrop_backend.repository;

import com.arjun.hotdrop_backend.dto.AdminUserQueryDto;
import com.arjun.hotdrop_backend.dto.AdminUserStatsDto;
import com.arjun.hotdrop_backend.enums.AdminUserSortBy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Builds parameterized native SQL queries for admin user filtering, sorting, pagination, and aggregate stats.
 */
@Repository
@RequiredArgsConstructor
public class AdminUserQueryRepository {

    public static final String DEFAULT_LOCATION = "India";

    private static final String FULL_NAME_EXPR =
            "LOWER(BTRIM(CONCAT(COALESCE(u.first_name, ''), ' ', COALESCE(u.last_name, ''))))";
    private static final String LOCATION_EXPR =
            "COALESCE(NULLIF(BTRIM(u.location), ''), '" + DEFAULT_LOCATION + "')";
    private static final String IS_ADMIN_EXPR =
            "CASE WHEN EXISTS ("
                    + "SELECT 1 FROM user_roles ur "
                    + "JOIN roles r ON r.id = ur.role_id "
                    + "WHERE ur.user_id = u.id AND r.role_name = 'ADMIN'"
                    + ") THEN 1 ELSE 0 END";
    private static final String NEVER_LOGGED_IN_RANK_EXPR =
            "CASE WHEN u.last_login_at IS NULL THEN 0 ELSE 1 END";

    private final EntityManager entityManager;

    public record BuiltQuery(String idSql, String countSql, Map<String, Object> parameters) {}

    public record PagedUserIds(List<UUID> ids, long totalElements) {}

    public BuiltQuery buildQuery(AdminUserQueryDto query) {
        AdminUserSortBy sortBy = query.getSortBy() != null ? query.getSortBy() : AdminUserSortBy.CREATED_AT;
        Sort.Direction direction = query.getSortDir() != null ? query.getSortDir() : Sort.Direction.DESC;
        String dir = direction == Sort.Direction.ASC ? "ASC" : "DESC";

        List<String> predicates = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();

        if (query.getSearch() != null && !query.getSearch().isBlank()) {
            String escapedPattern = "%" + escapeLikePattern(query.getSearch().trim()) + "%";
            predicates.add("("
                    + "u.first_name ILIKE :searchPattern ESCAPE '\\' "
                    + "OR u.last_name ILIKE :searchPattern ESCAPE '\\' "
                    + "OR " + FULL_NAME_EXPR + " ILIKE LOWER(:searchPattern) ESCAPE '\\' "
                    + "OR u.hotdrop_id ILIKE :searchPattern ESCAPE '\\' "
                    + "OR u.email ILIKE :searchPattern ESCAPE '\\' "
                    + "OR " + LOCATION_EXPR + " ILIKE :searchPattern ESCAPE '\\'"
                    + ")");
            params.put("searchPattern", escapedPattern);
        }

        if (query.getRole() != null) {
            predicates.add("EXISTS ("
                    + "SELECT 1 FROM user_roles ur "
                    + "JOIN roles r ON r.id = ur.role_id "
                    + "WHERE ur.user_id = u.id AND r.role_name = :roleName"
                    + ")");
            params.put("roleName", query.getRole().name());
        }

        if (query.getBanned() != null) {
            predicates.add("u.banned = :banned");
            params.put("banned", query.getBanned());
        }

        if (query.getEmailVerified() != null) {
            predicates.add("u.email_verified = :emailVerified");
            params.put("emailVerified", query.getEmailVerified());
        }

        if (query.getAuthProvider() != null) {
            predicates.add("u.auth_provider = :authProvider");
            params.put("authProvider", query.getAuthProvider().name());
        }

        if (query.getLocation() != null && !query.getLocation().isBlank()) {
            predicates.add(LOCATION_EXPR + " ILIKE :locationPattern ESCAPE '\\'");
            params.put("locationPattern", "%" + escapeLikePattern(query.getLocation().trim()) + "%");
        }

        if (query.getRegisteredFrom() != null) {
            predicates.add("u.created_at >= :registeredFromStart");
            params.put("registeredFromStart", query.getRegisteredFrom().atStartOfDay());
        }

        if (query.getRegisteredTo() != null) {
            predicates.add("u.created_at < :registeredToEnd");
            params.put("registeredToEnd", query.getRegisteredTo().plusDays(1).atStartOfDay());
        }

        if (query.getLastLoginFrom() != null) {
            predicates.add("u.last_login_at >= :lastLoginFromStart");
            params.put("lastLoginFromStart", query.getLastLoginFrom().atStartOfDay());
        }

        if (query.getLastLoginTo() != null) {
            predicates.add("u.last_login_at < :lastLoginToEnd");
            params.put("lastLoginToEnd", query.getLastLoginTo().plusDays(1).atStartOfDay());
        }

        if (query.getNeverLoggedIn() != null) {
            predicates.add(Boolean.TRUE.equals(query.getNeverLoggedIn())
                    ? "u.last_login_at IS NULL"
                    : "u.last_login_at IS NOT NULL");
        }

        String whereClause = predicates.isEmpty() ? "" : " WHERE " + String.join(" AND ", predicates) + " ";
        String idSql = buildIdSql(sortBy, dir, whereClause, !predicates.isEmpty());
        String countSql = "SELECT COUNT(*) FROM users u " + whereClause;

        return new BuiltQuery(idSql, countSql, params);
    }

    private String buildIdSql(AdminUserSortBy sortBy, String dir, String whereClause, boolean hasFilters) {
        if (isEngagementSort(sortBy)) {
            if (hasFilters) {
                // Single-reference MATERIALIZED CTE scopes the LEFT JOIN to filtered user IDs,
                // avoids full-table engagement aggregation, keeps zero-count users via LEFT JOIN,
                // and lets COUNT(<indexed FK column>) stay eligible for index-only scans.
                return switch (sortBy) {
                    case POST_COUNT -> "WITH filtered_users AS MATERIALIZED (SELECT u.id FROM users u " + whereClause + ") "
                            + "SELECT fu.id FROM filtered_users fu "
                            + "LEFT JOIN posts p ON p.user_id = fu.id "
                            + "GROUP BY fu.id "
                            + "ORDER BY COUNT(p.user_id) " + dir + ", fu.id ASC LIMIT :limit OFFSET :offset";
                    case FOLLOWER_COUNT -> "WITH filtered_users AS MATERIALIZED (SELECT u.id FROM users u " + whereClause + ") "
                            + "SELECT fu.id FROM filtered_users fu "
                            + "LEFT JOIN follows f ON f.following_id = fu.id "
                            + "GROUP BY fu.id "
                            + "ORDER BY COUNT(f.following_id) " + dir + ", fu.id ASC LIMIT :limit OFFSET :offset";
                    case FOLLOWING_COUNT -> "WITH filtered_users AS MATERIALIZED (SELECT u.id FROM users u " + whereClause + ") "
                            + "SELECT fu.id FROM filtered_users fu "
                            + "LEFT JOIN follows f ON f.follower_id = fu.id "
                            + "GROUP BY fu.id "
                            + "ORDER BY COUNT(f.follower_id) " + dir + ", fu.id ASC LIMIT :limit OFFSET :offset";
                    default -> throw new IllegalStateException("Unexpected engagement sort: " + sortBy);
                };
            }

            // Unfiltered engagement sort retains the direct grouped LEFT JOIN to avoid CTE overhead.
            String joinSql = switch (sortBy) {
                case POST_COUNT -> "LEFT JOIN (SELECT p.user_id, COUNT(*) AS cnt FROM posts p GROUP BY p.user_id) pc ON pc.user_id = u.id ";
                case FOLLOWER_COUNT -> "LEFT JOIN (SELECT f.following_id, COUNT(*) AS cnt FROM follows f GROUP BY f.following_id) flc ON flc.following_id = u.id ";
                case FOLLOWING_COUNT -> "LEFT JOIN (SELECT f.follower_id, COUNT(*) AS cnt FROM follows f GROUP BY f.follower_id) fgc ON fgc.follower_id = u.id ";
                default -> throw new IllegalStateException("Unexpected engagement sort: " + sortBy);
            };
            return "SELECT u.id FROM users u " + joinSql + buildOrderByClause(sortBy, dir) + " LIMIT :limit OFFSET :offset";
        }

        return "SELECT u.id FROM users u " + whereClause + buildOrderByClause(sortBy, dir) + " LIMIT :limit OFFSET :offset";
    }

    private boolean isEngagementSort(AdminUserSortBy sortBy) {
        return sortBy == AdminUserSortBy.POST_COUNT
                || sortBy == AdminUserSortBy.FOLLOWER_COUNT
                || sortBy == AdminUserSortBy.FOLLOWING_COUNT;
    }

    public PagedUserIds findPagedUserIds(AdminUserQueryDto query) {
        BuiltQuery built = buildQuery(query);
        long offset = (long) query.getPage() * query.getSize();

        Query idQuery = entityManager.createNativeQuery(built.idSql());
        bindParameters(idQuery, built.parameters());
        idQuery.setParameter("limit", query.getSize());
        idQuery.setParameter("offset", offset);

        List<?> rawIds = idQuery.getResultList();
        List<UUID> ids = new ArrayList<>(rawIds.size());
        for (Object raw : rawIds) {
            if (raw instanceof UUID uuid) {
                ids.add(uuid);
            } else if (raw != null) {
                ids.add(UUID.fromString(raw.toString()));
            }
        }

        // Skip redundant COUNT(*) query when page 0 already holds the entire result set.
        long totalElements;
        if (query.getPage() == 0 && ids.size() < query.getSize()) {
            totalElements = ids.size();
        } else {
            Query countQuery = entityManager.createNativeQuery(built.countSql());
            bindParameters(countQuery, built.parameters());
            totalElements = toLong(countQuery.getSingleResult());
        }

        return new PagedUserIds(ids, totalElements);
    }

    public AdminUserStatsDto fetchUserStats() {
        String statsSql = """
                SELECT
                    COUNT(*) AS total_users,
                    COUNT(*) FILTER (WHERE u.banned = FALSE) AS active_users,
                    COUNT(*) FILTER (WHERE u.banned = TRUE) AS banned_users,
                    COUNT(*) FILTER (WHERE EXISTS (
                        SELECT 1 FROM user_roles ur
                        JOIN roles r ON r.id = ur.role_id
                        WHERE ur.user_id = u.id AND r.role_name = 'ADMIN'
                    )) AS admin_users,
                    COUNT(*) FILTER (WHERE u.email_verified = TRUE) AS email_verified_users,
                    COUNT(*) FILTER (WHERE u.last_login_at IS NULL) AS never_logged_in_users
                FROM users u
                """;

        Object[] row = (Object[]) entityManager.createNativeQuery(statsSql).getSingleResult();
        return AdminUserStatsDto.builder()
                .totalUsers(toLong(row[0]))
                .activeUsers(toLong(row[1]))
                .bannedUsers(toLong(row[2]))
                .adminUsers(toLong(row[3]))
                .emailVerifiedUsers(toLong(row[4]))
                .neverLoggedInUsers(toLong(row[5]))
                .build();
    }

    private String buildOrderByClause(AdminUserSortBy sortBy, String dir) {
        return switch (sortBy) {
            case FIRST_NAME -> "ORDER BY LOWER(COALESCE(u.first_name, '')) " + dir + ", u.id ASC";
            case LAST_NAME -> "ORDER BY LOWER(COALESCE(u.last_name, '')) " + dir + ", u.id ASC";
            case FULL_NAME -> "ORDER BY " + FULL_NAME_EXPR + " " + dir + ", u.id ASC";
            case HOTDROP_ID -> "ORDER BY LOWER(COALESCE(u.hotdrop_id, '')) " + dir + ", u.id ASC";
            case EMAIL -> "ORDER BY LOWER(COALESCE(u.email, '')) " + dir + ", u.id ASC";
            case LOCATION -> "ORDER BY LOWER(" + LOCATION_EXPR + ") " + dir + ", u.id ASC";
            case CREATED_AT -> "ORDER BY u.created_at " + dir + ", u.id ASC";
            case UPDATED_AT -> "ORDER BY u.updated_at " + dir + ", u.id ASC";
            case LAST_LOGIN_AT -> "ORDER BY u.last_login_at " + dir + " NULLS LAST, u.id ASC";
            case NEVER_LOGGED_IN -> "ORDER BY " + NEVER_LOGGED_IN_RANK_EXPR + " " + dir
                    + ", u.last_login_at DESC NULLS LAST, u.created_at DESC, u.id ASC";
            case POST_COUNT -> "ORDER BY COALESCE(pc.cnt, 0) " + dir + ", u.id ASC";
            case FOLLOWER_COUNT -> "ORDER BY COALESCE(flc.cnt, 0) " + dir + ", u.id ASC";
            case FOLLOWING_COUNT -> "ORDER BY COALESCE(fgc.cnt, 0) " + dir + ", u.id ASC";
            case ROLE -> "ORDER BY " + IS_ADMIN_EXPR + " " + dir + ", u.created_at DESC, u.id ASC";
            case BANNED -> "ORDER BY u.banned " + dir + ", u.created_at DESC, u.id ASC";
            case EMAIL_VERIFIED -> "ORDER BY u.email_verified " + dir + ", u.created_at DESC, u.id ASC";
        };
    }

    private void bindParameters(Query query, Map<String, Object> parameters) {
        for (Map.Entry<String, Object> entry : parameters.entrySet()) {
            query.setParameter(entry.getKey(), entry.getValue());
        }
    }

    public static String escapeLikePattern(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return value != null ? Long.parseLong(value.toString()) : 0L;
    }
}
