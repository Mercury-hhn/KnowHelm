CREATE TABLE IF NOT EXISTS knowledge_mastery (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    knowledge_point_id BIGINT NOT NULL REFERENCES knowledge_point(id) ON DELETE CASCADE,
    mastery_score DOUBLE PRECISION NOT NULL DEFAULT 0,
    study_seconds BIGINT NOT NULL DEFAULT 0,
    correct_count INTEGER NOT NULL DEFAULT 0,
    wrong_count INTEGER NOT NULL DEFAULT 0,
    review_count INTEGER NOT NULL DEFAULT 0,
    last_source VARCHAR(32),
    last_event_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, knowledge_point_id)
);

CREATE INDEX IF NOT EXISTS idx_knowledge_mastery_course_user
    ON knowledge_mastery(course_id, user_id);

CREATE INDEX IF NOT EXISTS idx_knowledge_mastery_section_user
    ON knowledge_mastery(section_id, user_id);

CREATE TABLE IF NOT EXISTS knowledge_mastery_event (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    knowledge_point_id BIGINT NOT NULL REFERENCES knowledge_point(id) ON DELETE CASCADE,
    source_type VARCHAR(32) NOT NULL,
    source_id BIGINT,
    delta_score DOUBLE PRECISION NOT NULL,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    event_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_knowledge_mastery_event_user_course_time
    ON knowledge_mastery_event(user_id, course_id, event_time DESC);

CREATE INDEX IF NOT EXISTS idx_knowledge_mastery_event_point_time
    ON knowledge_mastery_event(knowledge_point_id, event_time DESC);

ALTER TABLE quiz
    ADD COLUMN IF NOT EXISTS section_id BIGINT REFERENCES section(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_quiz_section
    ON quiz(section_id);
