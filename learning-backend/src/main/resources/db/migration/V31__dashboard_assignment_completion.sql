-- Dashboard todo completion is a user-owned dismissal marker for assignments.
-- It is intentionally separate from submission state: checking a dashboard item
-- must not fabricate a submission or alter grading/peer-review lifecycle.
CREATE TABLE IF NOT EXISTS dashboard_assignment_completion (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    assignment_id BIGINT NOT NULL REFERENCES assignment(id) ON DELETE CASCADE,
    completed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, assignment_id)
);

CREATE INDEX IF NOT EXISTS idx_dashboard_assignment_completion_user
    ON dashboard_assignment_completion(user_id, completed_at DESC);
