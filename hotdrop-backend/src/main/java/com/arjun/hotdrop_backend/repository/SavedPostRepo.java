package com.arjun.hotdrop_backend.repository;

import com.arjun.hotdrop_backend.entity.SavedPost;
import com.arjun.hotdrop_backend.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
public interface SavedPostRepo extends JpaRepository<SavedPost, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO saved_posts (id, user_id, post_id, created_at)
            VALUES (:id, :userId, :postId, :createdAt)
            ON CONFLICT (user_id, post_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("postId") UUID postId,
            @Param("createdAt") LocalDateTime createdAt
    );

    @Modifying
    @Query("DELETE FROM SavedPost sp WHERE sp.user.id = :userId AND sp.post.id = :postId")
    int deleteByUserIdAndPostId(@Param("userId") UUID userId, @Param("postId") UUID postId);

    @Query(value = "SELECT sp.post_id FROM saved_posts sp WHERE sp.user_id = :userId AND sp.post_id IN (:postIds)", nativeQuery = true)
    Set<UUID> findSavedPostIdsByUserIdAndPostIds(
            @Param("userId") UUID userId,
            @Param("postIds") List<UUID> postIds
    );

    @Query(value = """
            SELECT sp FROM SavedPost sp
            JOIN FETCH sp.post p
            JOIN FETCH p.user u
            WHERE sp.user = :user AND u.banned = FALSE
            ORDER BY sp.createdAt DESC
            """,
            countQuery = """
            SELECT COUNT(sp) FROM SavedPost sp
            WHERE sp.user = :user AND sp.post.user.banned = FALSE
            """)
    Page<SavedPost> findActiveByUserOrderByCreatedAtDesc(@Param("user") User user, Pageable pageable);
}
