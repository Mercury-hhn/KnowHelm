-- First backend phase for assistant saved assets in the current V21 turn/activity schema.
-- Assets retain source snapshots after assistant sessions/turns are deleted.

CREATE TABLE IF NOT EXISTS ai_assistant_saved_asset (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE RESTRICT,
    source_session_id BIGINT NOT NULL,
    source_turn_id BIGINT NOT NULL,
    source_request_id VARCHAR(128) NOT NULL,
    source_capability VARCHAR(32) NOT NULL,
    kind VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    title VARCHAR(120) NOT NULL,
    selected_text TEXT,
    source_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    source_deleted_at TIMESTAMP,
    creator_user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    idempotency_key VARCHAR(160) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    duplicate_hash CHAR(64) NOT NULL,
    source_payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    citations JSONB NOT NULL DEFAULT '[]'::jsonb,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_ai_assistant_saved_asset_kind
        CHECK (kind IN ('NOTEBOOK', 'QUESTION_BANK_DRAFT')),
    CONSTRAINT ck_ai_assistant_saved_asset_status
        CHECK (status IN ('SAVED', 'DRAFT')),
    CONSTRAINT ck_ai_assistant_saved_asset_source_capability
        CHECK (source_capability IN ('CHAT', 'RESEARCH', 'QUIZ', 'SOLVE')),
    CONSTRAINT ck_ai_assistant_saved_asset_source_deleted_at
        CHECK ((source_deleted = FALSE AND source_deleted_at IS NULL)
            OR (source_deleted = TRUE AND source_deleted_at IS NOT NULL))
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_assistant_saved_asset_idempotency
    ON ai_assistant_saved_asset(user_id, idempotency_key);

CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_assistant_saved_asset_duplicate
    ON ai_assistant_saved_asset(user_id, duplicate_hash);

CREATE INDEX IF NOT EXISTS idx_ai_assistant_saved_asset_user_course
    ON ai_assistant_saved_asset(user_id, course_id, created_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_ai_assistant_saved_asset_source_session
    ON ai_assistant_saved_asset(source_session_id);

CREATE OR REPLACE FUNCTION mark_ai_assistant_saved_asset_source_deleted()
RETURNS trigger AS $$
BEGIN
    UPDATE ai_assistant_saved_asset
       SET source_deleted = TRUE,
           source_deleted_at = COALESCE(source_deleted_at, CURRENT_TIMESTAMP),
           updated_at = CURRENT_TIMESTAMP
     WHERE source_session_id = OLD.id
       AND source_deleted = FALSE;
    RETURN OLD;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ai_assistant_saved_asset_source_deleted ON ai_assistant_session;
CREATE TRIGGER trg_ai_assistant_saved_asset_source_deleted
BEFORE DELETE ON ai_assistant_session
FOR EACH ROW
EXECUTE FUNCTION mark_ai_assistant_saved_asset_source_deleted();
