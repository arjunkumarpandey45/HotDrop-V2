-- Targeted indexes for Admin All Users filtering, sorting, and stats.
-- Keeps existing indexes on posts(user_id, created_at DESC) and follows(following_id / follower_id, following_id) untouched.

-- Reverse lookup index for role=ADMIN/USER filtering, role sorting, and adminUsers stats count.
-- Existing PK is (user_id, role_id), which cannot efficiently serve lookups by role_id alone.
CREATE INDEX IF NOT EXISTS idx_user_roles_role_id_user_id
    ON user_roles (role_id, user_id);

-- Date & activity sorting + range filters with deterministic secondary tie-breaker (id ASC).
CREATE INDEX IF NOT EXISTS idx_users_created_at_id
    ON users (created_at DESC, id ASC);

CREATE INDEX IF NOT EXISTS idx_users_updated_at_id
    ON users (updated_at DESC, id ASC);

CREATE INDEX IF NOT EXISTS idx_users_last_login_at_id
    ON users (last_login_at DESC NULLS LAST, id ASC);

-- Partial index for "never logged in" filter, sort, and stats count.
CREATE INDEX IF NOT EXISTS idx_users_never_logged_in
    ON users (created_at DESC, id ASC)
    WHERE last_login_at IS NULL;

-- Partial index for banned account filter and stats count.
CREATE INDEX IF NOT EXISTS idx_users_banned_true
    ON users (id)
    WHERE banned = TRUE;

-- Filter index for auth_provider (LOCAL, GOOGLE, GITHUB).
CREATE INDEX IF NOT EXISTS idx_users_auth_provider
    ON users (auth_provider);

-- Case-insensitive sorting indexes matching admin ORDER BY expressions.
CREATE INDEX IF NOT EXISTS idx_users_lower_first_name
    ON users (LOWER(first_name), id ASC);

CREATE INDEX IF NOT EXISTS idx_users_lower_last_name
    ON users (LOWER(last_name), id ASC);

CREATE INDEX IF NOT EXISTS idx_users_lower_hotdrop_id
    ON users (LOWER(hotdrop_id), id ASC);

CREATE INDEX IF NOT EXISTS idx_users_lower_email
    ON users (LOWER(email), id ASC);
