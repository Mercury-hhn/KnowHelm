CREATE TABLE IF NOT EXISTS users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) UNIQUE,
    phone VARCHAR(20) UNIQUE,
    username VARCHAR(100),
    password_hash VARCHAR(255),
    role VARCHAR(20) NOT NULL DEFAULT 'STUDENT',
    nickname VARCHAR(100),
    avatar VARCHAR(500),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS admin_user_status (
    user_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS course (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    cover VARCHAR(500),
    tags VARCHAR(500),
    teacher_id BIGINT REFERENCES users(id),
    status INTEGER DEFAULT 1,
    view_count INTEGER DEFAULT 0,
    enroll_count INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS section (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    title VARCHAR(255) NOT NULL,
    sort INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS resource (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    type VARCHAR(50),
    url VARCHAR(1000),
    size BIGINT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS classroom (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    code VARCHAR(20) UNIQUE,
    description TEXT,
    teacher_id BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS class_member (
    id BIGSERIAL PRIMARY KEY,
    class_id BIGINT NOT NULL REFERENCES classroom(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(20) DEFAULT 'STUDENT',
    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(class_id, user_id)
);

CREATE TABLE IF NOT EXISTS enroll (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, course_id)
);

CREATE TABLE IF NOT EXISTS favorite (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, course_id)
);

CREATE TABLE IF NOT EXISTS progress (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    progress INTEGER DEFAULT 0,
    last_learn_at TIMESTAMP,
    UNIQUE(user_id, course_id, section_id)
);

CREATE TABLE IF NOT EXISTS study_session (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    resource_id BIGINT REFERENCES resource(id) ON DELETE SET NULL,
    source VARCHAR(50),
    status VARCHAR(20) DEFAULT 'ACTIVE',
    start_at TIMESTAMP,
    end_at TIMESTAMP,
    duration_seconds INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS assignment (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    class_id BIGINT REFERENCES classroom(id) ON DELETE SET NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    deadline TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS submission (
    id BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT NOT NULL REFERENCES assignment(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content TEXT,
    attachment VARCHAR(1000),
    score INTEGER,
    ai_comment TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    graded_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS notice (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    content TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS comment (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS course_rating (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    score INTEGER NOT NULL CHECK (score >= 1 AND score <= 5),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(course_id, user_id)
);

CREATE TABLE IF NOT EXISTS course_ai_profile (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    enabled BOOLEAN DEFAULT TRUE,
    persona_name VARCHAR(100),
    persona_description TEXT,
    tone VARCHAR(50),
    expertise_level INTEGER DEFAULT 3,
    friendliness_level INTEGER DEFAULT 3,
    citation_preference INTEGER DEFAULT 1,
    knowledge_outline TEXT,
    response_guidelines TEXT,
    sample_questions TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(course_id)
);

CREATE TABLE IF NOT EXISTS ai_rerank_metric (
    id BIGSERIAL PRIMARY KEY,
    teacher_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    scene VARCHAR(100),
    status VARCHAR(50),
    candidate_count INTEGER,
    returned_count INTEGER,
    adopted BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS assignment_audit (
    id BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT REFERENCES assignment(id) ON DELETE CASCADE,
    submission_id BIGINT REFERENCES submission(id) ON DELETE SET NULL,
    operator_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    action VARCHAR(64),
    source VARCHAR(64),
    before_score DECIMAL(5,2),
    after_score DECIMAL(5,2),
    before_state TEXT,
    after_state TEXT,
    message TEXT,
    ai_used BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS class_activity_log (
    id BIGSERIAL PRIMARY KEY,
    class_id BIGINT REFERENCES classroom(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    activity_type VARCHAR(50),
    title VARCHAR(255),
    summary TEXT,
    payload TEXT,
    importance INTEGER DEFAULT 0,
    occurred_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS teacher_profile (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    total_classes INTEGER DEFAULT 0,
    total_learners INTEGER DEFAULT 0,
    avg_grading_delay_hours DOUBLE PRECISION,
    active_classrooms_30d INTEGER DEFAULT 0,
    ai_review_sessions INTEGER DEFAULT 0,
    response_median_minutes DOUBLE PRECISION,
    satisfaction_score DOUBLE PRECISION,
    last_active_at TIMESTAMP,
    teaching_style VARCHAR(100),
    focus_tags TEXT,
    assistant_usage TEXT,
    preferences TEXT,
    highlights TEXT,
    alerts TEXT,
    ai_grading_ratio DOUBLE PRECISION,
    active_class_rank VARCHAR(50),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id)
);

CREATE TABLE IF NOT EXISTS user_profile (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    total_study_seconds BIGINT DEFAULT 0,
    completed_courses INTEGER DEFAULT 0,
    weekly_study_seconds BIGINT DEFAULT 0,
    monthly_study_seconds BIGINT DEFAULT 0,
    active_days_7d INTEGER DEFAULT 0,
    active_days_30d INTEGER DEFAULT 0,
    completion_rate DOUBLE PRECISION,
    consistency_score DOUBLE PRECISION,
    streak_days INTEGER DEFAULT 0,
    last_active_at TIMESTAMP,
    ai_session_count INTEGER DEFAULT 0,
    ai_session_ratio DOUBLE PRECISION,
    top_course_tags TEXT,
    preferred_difficulty VARCHAR(50),
    learning_motivation TEXT,
    learning_style VARCHAR(100),
    recent_stats TEXT,
    interests TEXT,
    weak_topics TEXT,
    risk_flags TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id)
);

CREATE TABLE IF NOT EXISTS learning_path (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    path_type VARCHAR(50) DEFAULT 'AI_RECOMMENDED',
    path_data JSONB NOT NULL DEFAULT '[]'::jsonb,
    total_points INTEGER DEFAULT 0,
    completed_points INTEGER DEFAULT 0,
    ai_reason TEXT,
    ai_confidence DOUBLE PRECISION,
    status VARCHAR(20) DEFAULT 'ACTIVE',
    started_at TIMESTAMP,
    completed_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS learning_path_progress (
    id BIGSERIAL PRIMARY KEY,
    path_id BIGINT NOT NULL REFERENCES learning_path(id) ON DELETE CASCADE,
    knowledge_point_id BIGINT,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    status VARCHAR(20) DEFAULT 'PENDING',
    score INTEGER,
    time_spent_seconds INTEGER DEFAULT 0,
    completed_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_course_teacher ON course(teacher_id);
CREATE INDEX IF NOT EXISTS idx_section_course ON section(course_id);
CREATE INDEX IF NOT EXISTS idx_resource_course ON resource(course_id);
CREATE INDEX IF NOT EXISTS idx_resource_section ON resource(section_id);
CREATE INDEX IF NOT EXISTS idx_classroom_teacher ON classroom(teacher_id);
CREATE INDEX IF NOT EXISTS idx_class_member_class ON class_member(class_id);
CREATE INDEX IF NOT EXISTS idx_class_member_user ON class_member(user_id);
CREATE INDEX IF NOT EXISTS idx_enroll_user ON enroll(user_id);
CREATE INDEX IF NOT EXISTS idx_enroll_course ON enroll(course_id);
CREATE INDEX IF NOT EXISTS idx_favorite_user ON favorite(user_id);
CREATE INDEX IF NOT EXISTS idx_progress_user ON progress(user_id);
CREATE INDEX IF NOT EXISTS idx_study_session_user ON study_session(user_id);
CREATE INDEX IF NOT EXISTS idx_assignment_course ON assignment(course_id);
CREATE INDEX IF NOT EXISTS idx_assignment_class ON assignment(class_id);
CREATE INDEX IF NOT EXISTS idx_submission_assignment ON submission(assignment_id);
CREATE INDEX IF NOT EXISTS idx_submission_user ON submission(user_id);
CREATE INDEX IF NOT EXISTS idx_comment_course ON comment(course_id);
CREATE INDEX IF NOT EXISTS idx_rating_course ON course_rating(course_id);
CREATE INDEX IF NOT EXISTS idx_assignment_audit_assignment ON assignment_audit(assignment_id);
CREATE INDEX IF NOT EXISTS idx_assignment_audit_created ON assignment_audit(created_at);
CREATE INDEX IF NOT EXISTS idx_class_activity_class ON class_activity_log(class_id);
CREATE INDEX IF NOT EXISTS idx_class_activity_created ON class_activity_log(created_at);
CREATE INDEX IF NOT EXISTS idx_ai_rerank_teacher ON ai_rerank_metric(teacher_id);
CREATE INDEX IF NOT EXISTS idx_user_profile_user ON user_profile(user_id);
CREATE INDEX IF NOT EXISTS idx_teacher_profile_user ON teacher_profile(user_id);
