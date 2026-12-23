CREATE TABLE IF NOT EXISTS calendar_event (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title VARCHAR(255) NOT NULL,
    date VARCHAR(10) NOT NULL,
    time VARCHAR(20),
    type VARCHAR(30) NOT NULL DEFAULT 'other',
    note TEXT,
    color VARCHAR(30),
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_calendar_event_user_date ON calendar_event (user_id, date);
