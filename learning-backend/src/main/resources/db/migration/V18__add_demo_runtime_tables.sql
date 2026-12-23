CREATE TABLE IF NOT EXISTS podcast (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    title VARCHAR(255) NOT NULL,
    script TEXT,
    audio_url VARCHAR(1000),
    status VARCHAR(50),
    duration_seconds INTEGER,
    review_comment TEXT,
    reviewed_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS achievement (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(100) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    icon VARCHAR(100),
    category VARCHAR(100) NOT NULL,
    threshold INTEGER,
    rarity VARCHAR(50),
    points INTEGER
);

CREATE TABLE IF NOT EXISTS user_achievement (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    achievement_id BIGINT NOT NULL REFERENCES achievement(id) ON DELETE CASCADE,
    progress INTEGER,
    unlocked BOOLEAN,
    unlocked_at TIMESTAMP,
    UNIQUE(user_id, achievement_id)
);

CREATE TABLE IF NOT EXISTS wrong_question (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    assignment_id BIGINT REFERENCES assignment(id) ON DELETE SET NULL,
    question_content TEXT NOT NULL,
    correct_answer TEXT,
    user_answer TEXT,
    explanation TEXT,
    mastered BOOLEAN DEFAULT FALSE,
    review_count INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    last_reviewed_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS video_progress (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    resource_id BIGINT NOT NULL REFERENCES resource(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    play_position NUMERIC,
    duration NUMERIC,
    completed BOOLEAN DEFAULT FALSE,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS document (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    class_id BIGINT REFERENCES classroom(id) ON DELETE SET NULL,
    visibility VARCHAR(50),
    file_name TEXT,
    file_type VARCHAR(255),
    file_url TEXT,
    file_path TEXT,
    status VARCHAR(50),
    chunk_count INTEGER DEFAULT 0,
    upload_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS document_chunk (
    id BIGSERIAL PRIMARY KEY,
    document_id BIGINT NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    chunk_index INTEGER NOT NULL,
    page_no INTEGER,
    content TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS document_chunk_embedding (
    id BIGSERIAL PRIMARY KEY,
    chunk_id BIGINT NOT NULL REFERENCES document_chunk(id) ON DELETE CASCADE,
    embedding TEXT NOT NULL,
    subject VARCHAR(100),
    grade VARCHAR(100),
    tags TEXT
);

CREATE INDEX IF NOT EXISTS idx_podcast_user ON podcast(user_id);
CREATE INDEX IF NOT EXISTS idx_podcast_course ON podcast(course_id);
CREATE INDEX IF NOT EXISTS idx_user_achievement_user ON user_achievement(user_id);
CREATE INDEX IF NOT EXISTS idx_wrong_question_user ON wrong_question(user_id);
CREATE INDEX IF NOT EXISTS idx_wrong_question_course ON wrong_question(course_id);
CREATE INDEX IF NOT EXISTS idx_video_progress_user ON video_progress(user_id);
CREATE INDEX IF NOT EXISTS idx_document_user ON document(user_id);
CREATE INDEX IF NOT EXISTS idx_document_course ON document(course_id);
CREATE INDEX IF NOT EXISTS idx_document_chunk_document ON document_chunk(document_id);
