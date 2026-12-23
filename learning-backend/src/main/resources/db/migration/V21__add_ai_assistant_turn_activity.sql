-- Durable assistant turns and ordered activity ledger for the current single-workspace schema.
-- Forward rollback strategy: disable the application read/write path first, then remove these
-- additive tables/columns in a later migration after verifying no retained audit data is needed.

CREATE TABLE IF NOT EXISTS ai_assistant_turn (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES ai_assistant_session(id) ON DELETE CASCADE,
    request_id VARCHAR(128) NOT NULL,
    status VARCHAR(24) NOT NULL,
    question TEXT NOT NULL,
    answer TEXT,
    result_payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    failure_code VARCHAR(80),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP,
    CONSTRAINT ck_ai_assistant_turn_status
        CHECK (status IN ('RUNNING', 'PERSISTED', 'FAILED', 'STOPPED')),
    CONSTRAINT uk_ai_assistant_turn_session_request UNIQUE (session_id, request_id),
    CONSTRAINT uk_ai_assistant_turn_session_id UNIQUE (session_id, id)
);

CREATE INDEX IF NOT EXISTS idx_ai_assistant_turn_session_created
    ON ai_assistant_turn(session_id, created_at ASC, id ASC);

CREATE TABLE IF NOT EXISTS ai_assistant_activity (
    id BIGSERIAL PRIMARY KEY,
    turn_id BIGINT NOT NULL REFERENCES ai_assistant_turn(id) ON DELETE CASCADE,
    sequence INTEGER NOT NULL,
    attempt INTEGER NOT NULL DEFAULT 1,
    type VARCHAR(48) NOT NULL,
    status VARCHAR(24) NOT NULL,
    summary VARCHAR(160) NOT NULL,
    duration_ms BIGINT,
    source_count INTEGER,
    failure_code VARCHAR(80),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_ai_assistant_activity_sequence CHECK (sequence > 0),
    CONSTRAINT ck_ai_assistant_activity_attempt CHECK (attempt > 0),
    CONSTRAINT ck_ai_assistant_activity_status
        CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED', 'SKIPPED', 'STOPPED')),
    CONSTRAINT ck_ai_assistant_activity_duration
        CHECK (duration_ms IS NULL OR duration_ms >= 0),
    CONSTRAINT ck_ai_assistant_activity_source_count
        CHECK (source_count IS NULL OR source_count >= 0),
    CONSTRAINT uk_ai_assistant_activity_turn_sequence UNIQUE (turn_id, sequence)
);

CREATE INDEX IF NOT EXISTS idx_ai_assistant_activity_turn_sequence
    ON ai_assistant_activity(turn_id, sequence ASC);

ALTER TABLE ai_assistant_message
    ADD COLUMN IF NOT EXISTS turn_id BIGINT,
    ADD COLUMN IF NOT EXISTS turn_ordinal SMALLINT;

CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_assistant_message_turn_ordinal
    ON ai_assistant_message(session_id, turn_id, turn_ordinal)
    WHERE turn_id IS NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'fk_ai_assistant_message_session_turn'
    ) THEN
        ALTER TABLE ai_assistant_message
            ADD CONSTRAINT fk_ai_assistant_message_session_turn
            FOREIGN KEY (session_id, turn_id)
            REFERENCES ai_assistant_turn(session_id, id)
            ON DELETE CASCADE;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'ck_ai_assistant_message_turn_ordinal'
    ) THEN
        ALTER TABLE ai_assistant_message
            ADD CONSTRAINT ck_ai_assistant_message_turn_ordinal
            CHECK (turn_ordinal IS NULL OR turn_ordinal > 0);
    END IF;
END $$;
