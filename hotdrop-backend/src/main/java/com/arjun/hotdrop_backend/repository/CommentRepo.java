package com.arjun.hotdrop_backend.repository;

import com.arjun.hotdrop_backend.entity.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface CommentRepo extends JpaRepository<Comment, UUID> {
    void deleteCommentById(UUID id);

    boolean existsById(@NonNull UUID id);

    Page<Comment> findByPostIdAndDeletedFalse(UUID postId, Pageable pageable);

    Page<Comment> findByPostIdAndDeletedFalseAndUserBannedFalse(UUID postId, Pageable pageable);

    @Query("SELECT c.post.id, COUNT(c) FROM Comment c WHERE c.post.id IN :postIds AND c.deleted = FALSE AND c.user.banned = FALSE GROUP BY c.post.id")
    List<Object[]> countActiveCommentsByPostIds(@Param("postIds") Collection<UUID> postIds);

    long countByPostIdAndDeletedFalse(UUID postId);
}
