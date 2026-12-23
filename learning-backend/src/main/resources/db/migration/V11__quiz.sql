CREATE TABLE IF NOT EXISTS quiz (
    id                 BIGSERIAL PRIMARY KEY,
    course_id          BIGINT,
    class_id           BIGINT,
    title              VARCHAR(200) NOT NULL,
    description        TEXT,
    duration_minutes   INT          NOT NULL DEFAULT 60,
    start_at           TIMESTAMP,
    end_at             TIMESTAMP,
    status             VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    shuffle_questions  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by         BIGINT,
    created_at         TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS quiz_question (
    id       BIGSERIAL PRIMARY KEY,
    quiz_id  BIGINT      NOT NULL REFERENCES quiz(id) ON DELETE CASCADE,
    type     VARCHAR(20) NOT NULL,
    content  TEXT        NOT NULL,
    options  JSONB,
    answer   JSONB,
    score    INT         NOT NULL DEFAULT 10,
    sort     INT         NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS quiz_attempt (
    id           BIGSERIAL PRIMARY KEY,
    quiz_id      BIGINT      NOT NULL REFERENCES quiz(id) ON DELETE CASCADE,
    user_id      BIGINT      NOT NULL,
    answers      JSONB,
    score        INT,
    status       VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS',
    started_at   TIMESTAMP NOT NULL DEFAULT NOW(),
    submitted_at TIMESTAMP,
    UNIQUE (quiz_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_quiz_course ON quiz (course_id);
CREATE INDEX IF NOT EXISTS idx_quiz_class ON quiz (class_id);
CREATE INDEX IF NOT EXISTS idx_quiz_attempt_user ON quiz_attempt (user_id, quiz_id);
