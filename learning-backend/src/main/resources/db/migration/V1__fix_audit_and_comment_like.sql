ALTER TABLE assignment_audit
  ALTER COLUMN action TYPE VARCHAR(64),
  ALTER COLUMN source TYPE VARCHAR(64),
  ALTER COLUMN before_state TYPE TEXT,
  ALTER COLUMN after_state TYPE TEXT,
  ALTER COLUMN message TYPE TEXT;

CREATE TABLE IF NOT EXISTS comment_like (
  id BIGSERIAL PRIMARY KEY,
  comment_id BIGINT NOT NULL REFERENCES comment(id) ON DELETE CASCADE,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  UNIQUE(comment_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_comment_like_comment ON comment_like(comment_id);
CREATE INDEX IF NOT EXISTS idx_comment_like_user ON comment_like(user_id);
