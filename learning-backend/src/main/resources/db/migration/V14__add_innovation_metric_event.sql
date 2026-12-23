CREATE TABLE IF NOT EXISTS innovation_metric_event (
    id BIGSERIAL PRIMARY KEY,
    teacher_id BIGINT NOT NULL,
    user_id BIGINT NULL,
    course_id BIGINT NULL,
    feature_key VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_innovation_metric_teacher_time
    ON innovation_metric_event (teacher_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_innovation_metric_feature_time
    ON innovation_metric_event (feature_key, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_innovation_metric_course_time
    ON innovation_metric_event (course_id, created_at DESC);
