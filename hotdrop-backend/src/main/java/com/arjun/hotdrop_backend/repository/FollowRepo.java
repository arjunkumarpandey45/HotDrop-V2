package com.arjun.hotdrop_backend.repository;
import com.arjun.hotdrop_backend.entity.Follow;
import com.arjun.hotdrop_backend.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FollowRepo extends JpaRepository<Follow, UUID> {
    Optional<Follow> findByFollowerAndFollowing(User follower, User following);
    boolean existsByFollowerAndFollowing(User follower, User following);
    List<Follow> findAllByFollowing(User targetUser);

    Page<Follow> findByFollower(User follower, Pageable pageable);
    Page<Follow> findByFollowing(User following, Pageable pageable);
    Page<Follow> findByFollowerAndFollowingBannedFalse(User follower, Pageable pageable);
    Page<Follow> findByFollowingAndFollowerBannedFalse(User following, Pageable pageable);
    int countByFollowing(User user); 
    int countByFollower(User user);
    int countByFollowingAndFollowerBannedFalse(User user);
    int countByFollowerAndFollowingBannedFalse(User user);

    @Query("SELECT f.following.id, COUNT(f) FROM Follow f WHERE f.following.id IN :userIds GROUP BY f.following.id")
    List<Object[]> countFollowersByUserIds(@Param("userIds") List<UUID> userIds);

    @Query("SELECT f.follower.id, COUNT(f) FROM Follow f WHERE f.follower.id IN :userIds GROUP BY f.follower.id")
    List<Object[]> countFollowingByUserIds(@Param("userIds") List<UUID> userIds);

}