-- New server-credited seconds are attributed to their actual calendar day.
-- Existing sessions have no interval history: retain their unallocated seconds
-- on the original start day rather than fabricate a cross-day distribution.
CREATE TABLE IF NOT EXISTS study_session_daily (
    session_id BIGINT NOT NULL REFERENCES study_session(id) ON DELETE CASCADE,
    stat_date DATE NOT NULL,
    duration_seconds INT NOT NULL CHECK (duration_seconds > 0 AND duration_seconds <= 14400),
    PRIMARY KEY (session_id, stat_date)
);

CREATE INDEX IF NOT EXISTS idx_study_session_daily_date ON study_session_daily(stat_date);

CREATE OR REPLACE VIEW study_session_daily_stat AS
SELECT s.id AS session_id, s.user_id, s.course_id, s.status, d.stat_date, d.duration_seconds
FROM study_session s
JOIN study_session_daily d ON d.session_id = s.id
UNION ALL
SELECT s.id AS session_id, s.user_id, s.course_id, s.status, CAST(s.start_at AS DATE) AS stat_date,
       GREATEST(0, LEAST(14400, COALESCE(s.duration_seconds, 0))) - COALESCE(d.allocated_seconds, 0) AS duration_seconds
FROM study_session s
LEFT JOIN (
    SELECT session_id, SUM(duration_seconds) AS allocated_seconds
    FROM study_session_daily
    GROUP BY session_id
) d ON d.session_id = s.id
WHERE GREATEST(0, LEAST(14400, COALESCE(s.duration_seconds, 0))) > COALESCE(d.allocated_seconds, 0);
