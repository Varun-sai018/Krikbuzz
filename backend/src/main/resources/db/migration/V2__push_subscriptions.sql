CREATE TABLE IF NOT EXISTS push_subscriptions (
    id BIGSERIAL PRIMARY KEY,
    match_id TEXT NOT NULL,
    user_id BIGINT NOT NULL,
    endpoint TEXT NOT NULL,
    p256dh TEXT,
    auth TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_push_match FOREIGN KEY (match_id) REFERENCES matches(id),
    CONSTRAINT fk_push_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT uq_push_match_endpoint UNIQUE (match_id, endpoint)
);
