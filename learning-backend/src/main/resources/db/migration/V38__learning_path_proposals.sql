-- V38: DeepTutor M3 #6 - Learning path diff proposals & optimistic locking version

ALTER TABLE learning_path
    ADD COLUMN IF NOT EXISTS version INT NOT NULL DEFAULT 1;

CREATE TABLE IF NOT EXISTS learning_path_proposal (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    path_id BIGINT REFERENCES learning_path(id) ON DELETE CASCADE,
    base_version INT NOT NULL DEFAULT 1,
    status VARCHAR(24) NOT NULL DEFAULT 'PROPOSED',
    summary TEXT,
    diff_json JSONB NOT NULL,
    evidence_json JSONB,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_learning_path_proposal_user_course
    ON learning_path_proposal (user_id, course_id, status, created_at DESC);
