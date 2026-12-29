package com.arjun.hotdrop_backend.security;

import com.arjun.hotdrop_backend.config.RedisConfig;
import com.arjun.hotdrop_backend.dto.UserResponseOnSearchDto;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.mapper.UserMapper;
import com.arjun.hotdrop_backend.repository.CommentRepo;
import com.arjun.hotdrop_backend.repository.LikeRepo;
import com.arjun.hotdrop_backend.repository.PostRepo;
import com.arjun.hotdrop_backend.repository.UserRepo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.redis.cache.RedisCacheConfiguration;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PublicUserPrivacyTest {

    @Test
    @DisplayName("RedisCacheConfiguration should ignore removed profileImagePublicId field when reading legacy cached DTOs")
    void redisCacheConfiguration_IgnoresRemovedUnknownFields() {
        RedisConfig redisConfig = new RedisConfig();
        RedisCacheConfiguration cacheConfig = redisConfig.redisCacheConfiguration(Duration.ofMinutes(10));
        UserResponseOnSearchDto currentDto = UserResponseOnSearchDto.builder()
                .id(UUID.fromString("11111111-1111-1111-1111-111111111111"))
                .firstName("Arjun")
                .lastName("Pandey")
                .hotdropId("arjun_dev")
                .email(null)
                .location("India")
                .postCount(1)
                .followerCount(2)
                .followingCount(3)
                .isOwner(false)
                .build();

        ByteBuffer serialized = cacheConfig.getValueSerializationPair().write(currentDto);
        String json = StandardCharsets.UTF_8.decode(serialized).toString();
        String legacyJson = json.replaceFirst("\\{", "{\"profileImagePublicId\":\"legacy_public_id\",");

        Object deserialized = cacheConfig.getValueSerializationPair()
                .read(ByteBuffer.wrap(legacyJson.getBytes(StandardCharsets.UTF_8)));

        assertThat(deserialized).isInstanceOf(UserResponseOnSearchDto.class);
        UserResponseOnSearchDto dto = (UserResponseOnSearchDto) deserialized;
        assertThat(dto.getHotdropId()).isEqualTo("arjun_dev");
        assertThat(dto.getEmail()).isNull();
    }

    @Test
    @DisplayName("UserMapper.toSearchResponseDto should hide email for guests and expose it for signed-in viewers")
    void toSearchResponseDto_EmailVisibility() {
        UserMapper mapper = new UserMapper();
        User user = User.builder()
                .id(UUID.randomUUID())
                .firstName("Arjun")
                .lastName("Pandey")
                .hotdropId("arjun_dev")
                .email("arjun@hotdrop.io")
                .location("Mumbai, India")
                .build();

        UserResponseOnSearchDto guestDto = mapper.toSearchResponseDto(user, false, 2, 5, 3, false);
        assertThat(guestDto.getEmail()).isNull();
        assertThat(guestDto.getLocation()).isEqualTo("Mumbai, India");

        UserResponseOnSearchDto authDto = mapper.toSearchResponseDto(user, false, 2, 5, 3, true);
        assertThat(authDto.getEmail()).isEqualTo("arjun@hotdrop.io");
    }

    @Test
    @DisplayName("UserResponseOnSearchDto should not expose unused profileImagePublicId field")
    void userResponseOnSearchDto_NoPublicIdField() {
        boolean hasPublicId = Arrays.stream(UserResponseOnSearchDto.class.getDeclaredFields())
                .anyMatch(f -> f.getName().equals("profileImagePublicId"));
        assertThat(hasPublicId).isFalse();
    }

    @Test
    @DisplayName("UserRepo.searchTop5Users query should exclude banned users with proper OR precedence")
    void userRepo_SearchTop5Users_ExcludesBannedUsers() throws NoSuchMethodException {
        Method method = UserRepo.class.getMethod("searchTop5Users", String.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value())
                .contains("u.banned = FALSE")
                .contains("AND (");
    }

    @Test
    @DisplayName("PostRepo.searchFeedEngine data and count queries should exclude posts by banned authors without ambiguous joins")
    void postRepo_SearchFeedEngine_ExcludesBannedAuthors() throws NoSuchMethodException {
        Method method = PostRepo.class.getMethod("searchFeedEngine", String.class, Pageable.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value())
                .contains("EXISTS (SELECT 1 FROM users u WHERE u.id = p.user_id AND u.banned = FALSE)")
                .doesNotContain("JOIN users");
        assertThat(query.countQuery())
                .contains("EXISTS (SELECT 1 FROM users u WHERE u.id = p.user_id AND u.banned = FALSE)")
                .doesNotContain("JOIN users");
    }

    @Test
    @DisplayName("LikeRepo.countActiveLikesByPostIds should exclude banned users and group by post id")
    void likeRepo_CountActiveLikesByPostIds_QueryCheck() throws NoSuchMethodException {
        Method method = LikeRepo.class.getMethod("countActiveLikesByPostIds", java.util.Collection.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value())
                .contains("l.post.id IN :postIds")
                .contains("l.user.banned = FALSE")
                .contains("GROUP BY l.post.id");
    }

    @Test
    @DisplayName("CommentRepo.countActiveCommentsByPostIds should exclude deleted comments and banned users and group by post id")
    void commentRepo_CountActiveCommentsByPostIds_QueryCheck() throws NoSuchMethodException {
        Method method = CommentRepo.class.getMethod("countActiveCommentsByPostIds", java.util.Collection.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value())
                .contains("c.post.id IN :postIds")
                .contains("c.deleted = FALSE")
                .contains("c.user.banned = FALSE")
                .contains("GROUP BY c.post.id");
    }
}
