CREATE TABLE IF NOT EXISTS peer_review_task (
    id            BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT      NOT NULL REFERENCES assignment(id) ON DELETE CASCADE,
    peer_count    INT         NOT NULL DEFAULT 2,
    rubric        TEXT,
    max_score     INT         NOT NULL DEFAULT 100,
    status        VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_by    BIGINT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS peer_review_assignment (
    id            BIGSERIAL PRIMARY KEY,
    task_id       BIGINT NOT NULL REFERENCES peer_review_task(id) ON DELETE CASCADE,
    reviewer_id   BIGINT NOT NULL,
    submission_id BIGINT NOT NULL,
    UNIQUE (task_id, reviewer_id, submission_id)
);

CREATE TABLE IF NOT EXISTS peer_review_result (
    id            BIGSERIAL PRIMARY KEY,
    task_id       BIGINT NOT NULL REFERENCES peer_review_task(id) ON DELETE CASCADE,
    reviewer_id   BIGINT NOT NULL,
    submission_id BIGINT NOT NULL,
    score         INT,
    comment       TEXT,
    submitted_at  TIMESTAMPTZ,
    UNIQUE (task_id, reviewer_id, submission_id)
);
