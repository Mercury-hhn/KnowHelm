-- V36: Recoverable streaming turns (partial persistence, finish_reason, continuation)
-- and three-layer inspectable memory (L1 traces -> L2 evidence-linked facts -> L3 synthesis).

ALTER TABLE ai_assistant_turn
    ADD COLUMN IF NOT EXISTS partial_content TEXT,
    ADD COLUMN IF NOT EXISTS finish_reason VARCHAR(32),
    ADD COLUMN IF NOT EXISTS continuation_of_turn_id BIGINT REFERENCES ai_assistant_turn(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS last_flushed_at TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_ai_assistant_turn_session_status
    ON ai_assistant_turn (session_id, status, updated_at DESC);

ALTER TABLE ai_assistant_memory
    ADD COLUMN IF NOT EXISTS memory_layer VARCHAR(8) NOT NULL DEFAULT 'L2',
    ADD COLUMN IF NOT EXISTS source_type VARCHAR(32),
    ADD COLUMN IF NOT EXISTS source_ref_id BIGINT,
    ADD COLUMN IF NOT EXISTS evidence_ids_json JSONB,
    ADD COLUMN IF NOT EXISTS confidence DOUBLE PRECISION DEFAULT 0.85;

CREATE INDEX IF NOT EXISTS idx_ai_assistant_memory_layer
    ON ai_assistant_memory (user_id, course_id, memory_layer)
    WHERE deleted_at IS NULL;
