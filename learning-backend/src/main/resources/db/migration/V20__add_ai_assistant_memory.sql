CREATE TABLE IF NOT EXISTS ai_assistant_memory (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT,
    scope_type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    source_session_id BIGINT,
    source_message_id BIGINT,
    source_turn_id VARCHAR(120),
    use_count INTEGER NOT NULL DEFAULT 0,
    last_used_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMP,
    CONSTRAINT chk_ai_assistant_memory_scope
        CHECK (scope_type IN ('course', 'account')),
    CONSTRAINT chk_ai_assistant_memory_status
        CHECK (status IN ('suggestion', 'active', 'deactivated', 'deleted')),
    CONSTRAINT chk_ai_assistant_memory_scope_course
        CHECK ((scope_type = 'course' AND course_id IS NOT NULL) OR (scope_type = 'account' AND course_id IS NULL)),
    CONSTRAINT fk_ai_assistant_memory_session
        FOREIGN KEY (source_session_id) REFERENCES ai_assistant_session(id) ON DELETE SET NULL,
    CONSTRAINT fk_ai_assistant_memory_message
        FOREIGN KEY (source_message_id) REFERENCES ai_assistant_message(id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_ai_assistant_memory_user_status
    ON ai_assistant_memory(user_id, status, updated_at DESC)
    WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_ai_assistant_memory_user_course_status
    ON ai_assistant_memory(user_id, course_id, status, updated_at DESC)
    WHERE deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS ai_assistant_memory_usage (
    id BIGSERIAL PRIMARY KEY,
    memory_id BIGINT NOT NULL REFERENCES ai_assistant_memory(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL,
    course_id BIGINT,
    session_id BIGINT REFERENCES ai_assistant_session(id) ON DELETE SET NULL,
    turn_id VARCHAR(120),
    activity_type VARCHAR(60) NOT NULL,
    used_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ai_assistant_memory_usage_memory
    ON ai_assistant_memory_usage(memory_id, used_at DESC);

CREATE INDEX IF NOT EXISTS idx_ai_assistant_memory_usage_user_course
    ON ai_assistant_memory_usage(user_id, course_id, used_at DESC);
