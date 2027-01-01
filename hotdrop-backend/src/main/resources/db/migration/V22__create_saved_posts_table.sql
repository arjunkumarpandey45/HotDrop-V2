CREATE TABLE saved_posts (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    post_id UUID NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,

    CONSTRAINT pk_saved_posts PRIMARY KEY (id),
    CONSTRAINT uk_saved_posts_user_post UNIQUE (user_id, post_id),
    CONSTRAINT fk_saved_posts_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_saved_posts_post FOREIGN KEY (post_id)
        REFERENCES posts (id) ON DELETE CASCADE
);

CREATE INDEX idx_saved_posts_user_created_at
    ON saved_posts (user_id, created_at DESC);

CREATE INDEX idx_saved_posts_post_id
    ON saved_posts (post_id);
