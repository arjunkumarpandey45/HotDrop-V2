-- 1. Post Likes: Missing FK index on post_id
CREATE INDEX IF NOT EXISTS idx_post_likes_post_id
    ON post_likes(post_id);

-- 2. Comments: Upgrade for soft-delete + sorting, and add user_id FK index
DROP INDEX IF EXISTS idx_comments_post_id;
CREATE INDEX IF NOT EXISTS idx_comments_post_id_active_created
    ON comments(post_id, created_at DESC)
    WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_comments_user_id
    ON comments(user_id);

-- 3. Notifications: Add sender_id FK index + include dismissed in unread partial index
CREATE INDEX IF NOT EXISTS idx_notifications_sender_id
    ON notifications(sender_id);

DROP INDEX IF EXISTS idx_notifications_recipient_unread;
CREATE INDEX IF NOT EXISTS idx_notifications_recipient_unread
    ON notifications(recipient_id)
    WHERE is_read = FALSE AND dismissed = FALSE;

-- 4. Posts: Upgrade user_id index to cover profile feed sorting
DROP INDEX IF EXISTS idx_posts_user_id;
CREATE INDEX IF NOT EXISTS idx_posts_user_id_created_at
    ON posts(user_id, created_at DESC);

-- 5. Follows: Drop redundant index
DROP INDEX IF EXISTS idx_follows_follower_id;