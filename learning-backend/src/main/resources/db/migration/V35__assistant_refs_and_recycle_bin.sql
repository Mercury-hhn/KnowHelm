-- V35: DeepTutor M1 - Assistant sticky/per-turn references, reading context & soft-delete recycle bin

ALTER TABLE ai_assistant_session
    ADD COLUMN IF NOT EXISTS pinned_refs_json TEXT,
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP NULL;

CREATE INDEX IF NOT EXISTS idx_ai_assistant_session_user_deleted
    ON ai_assistant_session (user_id, deleted_at, updated_at DESC);

ALTER TABLE ai_assistant_turn
    ADD COLUMN IF NOT EXISTS attached_refs_json JSONB,
    ADD COLUMN IF NOT EXISTS reading_context_json JSONB;

ALTER TABLE ai_assistant_saved_asset
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP NULL;

CREATE INDEX IF NOT EXISTS idx_ai_assistant_saved_asset_user_deleted
    ON ai_assistant_saved_asset (user_id, deleted_at, updated_at DESC);
