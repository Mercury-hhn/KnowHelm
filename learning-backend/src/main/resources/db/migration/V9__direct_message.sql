CREATE TABLE IF NOT EXISTS direct_message (
    id         BIGSERIAL PRIMARY KEY,
    sender_id  BIGINT       NOT NULL,
    receiver_id BIGINT      NOT NULL,
    content    TEXT         NOT NULL,
    is_read    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_dm_receiver ON direct_message (receiver_id, is_read);
CREATE INDEX IF NOT EXISTS idx_dm_conversation ON direct_message (sender_id, receiver_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_dm_conversation2 ON direct_message (receiver_id, sender_id, created_at DESC);
