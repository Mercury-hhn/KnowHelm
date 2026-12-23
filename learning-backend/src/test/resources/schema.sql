-- LEGACY_REFERENCE_ONLY
-- Test runtime uses PostgreSQL via application-test.yml. This file is kept only as a
-- historical H2/MySQL-style reference and must not be treated as the canonical test schema.
DROP TABLE IF EXISTS class_activity_log;
DROP TABLE IF EXISTS assignment_audit;
DROP TABLE IF EXISTS submission;
DROP TABLE IF EXISTS assignment;
DROP TABLE IF EXISTS class_member;
DROP TABLE IF EXISTS classroom;
DROP TABLE IF EXISTS resource;
DROP TABLE IF EXISTS section;
DROP TABLE IF EXISTS course_ai_profile;
DROP TABLE IF EXISTS course;
DROP TABLE IF EXISTS teacher_profile;
DROP TABLE IF EXISTS user_profile;
DROP TABLE IF EXISTS ai_rerank_metric;
DROP TABLE IF EXISTS study_session;
DROP TABLE IF EXISTS favorite;
DROP TABLE IF EXISTS progress;
DROP TABLE IF EXISTS enroll;
DROP TABLE IF EXISTS comment_like;
DROP TABLE IF EXISTS comment;
DROP TABLE IF EXISTS notice;
DROP TABLE IF EXISTS admin_user_status;
DROP TABLE IF EXISTS `user`;

CREATE TABLE `user` (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(100),
    phone VARCHAR(20),
    username VARCHAR(50),
    password_hash VARCHAR(200),
    role VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    nickname VARCHAR(50),
    avatar VARCHAR(255),
    created_at TIMESTAMP
);
CREATE UNIQUE INDEX idx_user_email ON `user`(email);
CREATE UNIQUE INDEX idx_user_phone ON `user`(phone);
CREATE UNIQUE INDEX idx_user_username ON `user`(username);

CREATE TABLE admin_user_status (
    user_id BIGINT PRIMARY KEY,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    updated_at TIMESTAMP
);

CREATE TABLE course (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    cover VARCHAR(255),
    tags VARCHAR(200),
    teacher_id BIGINT,
    status INT DEFAULT 1,
    view_count INT DEFAULT 0,
    enroll_count INT DEFAULT 0,
    created_at TIMESTAMP
);

CREATE TABLE course_ai_profile (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT NOT NULL UNIQUE,
    enabled TINYINT(1) DEFAULT 0,
    persona_name VARCHAR(120),
    persona_description TEXT,
    tone VARCHAR(60),
    expertise_level INT,
    friendliness_level INT,
    citation_preference INT,
    knowledge_outline TEXT,
    response_guidelines TEXT,
    sample_questions TEXT,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE TABLE section (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT,
    class_id BIGINT,
    title VARCHAR(200) NOT NULL,
    sort INT DEFAULT 0,
    created_at TIMESTAMP
);
CREATE INDEX idx_section_course ON section(course_id);

CREATE TABLE resource (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT NOT NULL,
    section_id BIGINT,
    type VARCHAR(50),
    url VARCHAR(255),
    size BIGINT,
    created_at TIMESTAMP
);
CREATE INDEX idx_resource_course ON resource(course_id);

CREATE TABLE enroll (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    created_at TIMESTAMP
);
CREATE INDEX idx_enroll_user ON enroll(user_id);
CREATE INDEX idx_enroll_course ON enroll(course_id);

CREATE TABLE progress (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    section_id BIGINT,
    progress INT,
    last_learn_at TIMESTAMP
);
CREATE INDEX idx_progress_user_course ON progress(user_id, course_id);

CREATE TABLE study_session (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT,
    section_id BIGINT,
    resource_id BIGINT,
    source VARCHAR(40),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    start_at TIMESTAMP NOT NULL,
    end_at TIMESTAMP,
    duration_seconds INT DEFAULT 0,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);
CREATE INDEX idx_session_user ON study_session(user_id, start_at);

CREATE TABLE ai_rerank_metric (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    teacher_id BIGINT,
    scene VARCHAR(80),
    status VARCHAR(20),
    candidate_count INT,
    returned_count INT,
    adopted TINYINT,
    created_at TIMESTAMP
);
CREATE INDEX idx_ai_rerank_teacher_time ON ai_rerank_metric(teacher_id, created_at);
CREATE INDEX idx_ai_rerank_scene ON ai_rerank_metric(scene);

CREATE TABLE user_profile (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    total_study_seconds BIGINT DEFAULT 0,
    completed_courses INT DEFAULT 0,
    weekly_study_seconds BIGINT DEFAULT 0,
    monthly_study_seconds BIGINT DEFAULT 0,
    active_days_7d INT DEFAULT 0,
    active_days_30d INT DEFAULT 0,
    completion_rate DOUBLE DEFAULT 0,
    consistency_score DOUBLE DEFAULT 0,
    streak_days INT DEFAULT 0,
    last_active_at TIMESTAMP,
    ai_session_count INT DEFAULT 0,
    ai_session_ratio DOUBLE DEFAULT 0,
    top_course_tags CLOB,
    preferred_difficulty VARCHAR(32),
    learning_motivation VARCHAR(64),
    learning_style VARCHAR(64),
    recent_stats CLOB,
    interests CLOB,
    weak_topics CLOB,
    risk_flags CLOB,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE TABLE teacher_profile (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    total_classes INT DEFAULT 0,
    total_learners INT DEFAULT 0,
    avg_grading_delay_hours DOUBLE DEFAULT 0,
    active_classrooms30d INT DEFAULT 0,
    ai_review_sessions INT DEFAULT 0,
    response_median_minutes DOUBLE DEFAULT 0,
    satisfaction_score DOUBLE DEFAULT 0,
    last_active_at TIMESTAMP,
    teaching_style VARCHAR(64),
    focus_tags CLOB,
    assistant_usage CLOB,
    preferences CLOB,
    highlights CLOB,
    ai_grading_ratio DOUBLE DEFAULT 0,
    active_class_rank CLOB,
    alerts CLOB,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE TABLE favorite (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    created_at TIMESTAMP
);
CREATE INDEX idx_favorite_user ON favorite(user_id);

CREATE TABLE classroom (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    code VARCHAR(20) NOT NULL,
    description VARCHAR(255),
    teacher_id BIGINT NOT NULL,
    created_at TIMESTAMP
);
CREATE UNIQUE INDEX idx_classroom_code ON classroom(code);

CREATE TABLE class_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    class_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'STUDENT',
    joined_at TIMESTAMP
);
CREATE INDEX idx_class_member_class ON class_member(class_id);
CREATE INDEX idx_class_member_user ON class_member(user_id);

CREATE TABLE assignment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT,
    class_id BIGINT,
    title VARCHAR(200) NOT NULL,
    description CLOB,
    deadline TIMESTAMP,
    created_at TIMESTAMP
);

CREATE TABLE submission (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    content CLOB,
    attachment VARCHAR(255),
    score INT,
    ai_comment CLOB,
    created_at TIMESTAMP,
    graded_at TIMESTAMP
);
CREATE INDEX idx_submission_assignment ON submission(assignment_id);
CREATE INDEX idx_submission_user ON submission(user_id);

CREATE TABLE assignment_audit (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    submission_id BIGINT,
    operator_id BIGINT NOT NULL,
    action VARCHAR(64) NOT NULL,
    source VARCHAR(64),
    before_score DOUBLE,
    after_score DOUBLE,
    before_state CLOB,
    after_state CLOB,
    message CLOB,
    ai_used TINYINT DEFAULT 0,
    created_at TIMESTAMP
);
CREATE INDEX idx_assignment_audit_assignment ON assignment_audit(assignment_id, created_at);
CREATE INDEX idx_assignment_audit_operator ON assignment_audit(operator_id, created_at);

CREATE TABLE class_activity_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    class_id BIGINT,
    course_id BIGINT,
    user_id BIGINT,
    activity_type VARCHAR(40) NOT NULL,
    title VARCHAR(160),
    summary VARCHAR(255),
    payload CLOB,
    importance INT DEFAULT 0,
    occurred_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP
);
CREATE INDEX idx_activity_class ON class_activity_log(class_id, occurred_at DESC);
CREATE INDEX idx_activity_course ON class_activity_log(course_id, occurred_at DESC);
CREATE INDEX idx_activity_user ON class_activity_log(user_id, occurred_at DESC);
CREATE INDEX idx_activity_type ON class_activity_log(activity_type, occurred_at DESC);

CREATE TABLE notice (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    content CLOB,
    priority VARCHAR(20) DEFAULT 'NORMAL',
    created_at TIMESTAMP,
    created_by BIGINT
);

CREATE TABLE admin_settings (
    id BIGINT PRIMARY KEY,
    platform_name VARCHAR(255) NOT NULL,
    description CLOB,
    contact_email VARCHAR(255),
    allow_registration BOOLEAN DEFAULT TRUE,
    enable_ai BOOLEAN DEFAULT TRUE,
    maintenance_mode BOOLEAN DEFAULT FALSE,
    updated_at TIMESTAMP,
    updated_by BIGINT
);

CREATE TABLE comment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    content CLOB,
    created_at TIMESTAMP
);
CREATE INDEX idx_comment_course ON comment(course_id);

CREATE TABLE comment_like (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    comment_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at TIMESTAMP,
    UNIQUE(comment_id, user_id)
);
CREATE INDEX idx_comment_like_comment ON comment_like(comment_id);
CREATE INDEX idx_comment_like_user ON comment_like(user_id);

-- 初始测试数据
INSERT INTO `user` (id, email, username, role, nickname, password_hash, created_at) VALUES
  (1, 'student@example.com', 'student', 'STUDENT', 'Student', NULL, CURRENT_TIMESTAMP),
  (2, 'teacher@example.com', 'teacher', 'TEACHER', 'Teacher', NULL, CURRENT_TIMESTAMP),
  (3, 'admin@example.com', 'admin', 'ADMIN', 'Admin', '$2b$12$63LM2mGbc7VYyUZM6jmyr.V01wLujo7UAKj/.G.mCITOxjlDkLtKi', CURRENT_TIMESTAMP);

INSERT INTO course (id, title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at) VALUES
  (1, 'Java Basics', 'Introductory Java course', '/files/sample-cover.jpg', 'java,intro', 2, 1, 120, 45, CURRENT_TIMESTAMP),
  (2, 'AI Overview', 'Understand AI foundations', '/files/ai-cover.jpg', 'ai,intro', 2, 1, 80, 30, CURRENT_TIMESTAMP);

INSERT INTO section (id, course_id, title, sort, created_at) VALUES
  (1, 1, 'Getting Started', 1, CURRENT_TIMESTAMP),
  (2, 1, 'OOP Concepts', 2, CURRENT_TIMESTAMP),
  (3, 2, 'Background', 1, CURRENT_TIMESTAMP);

INSERT INTO resource (id, course_id, section_id, type, url, size, created_at) VALUES
  (1, 1, 1, 'video', '/files/lesson1.mp4', 1024, CURRENT_TIMESTAMP),
  (2, 1, 2, 'pdf', '/files/notes.pdf', 2048, CURRENT_TIMESTAMP);

INSERT INTO enroll (id, user_id, course_id, created_at) VALUES
  (1, 1, 1, CURRENT_TIMESTAMP);

INSERT INTO progress (id, user_id, course_id, section_id, progress, last_learn_at) VALUES
  (1, 1, 1, 1, 60, CURRENT_TIMESTAMP);

INSERT INTO favorite (id, user_id, course_id, created_at) VALUES
  (1, 1, 1, CURRENT_TIMESTAMP);

INSERT INTO assignment (id, course_id, class_id, title, description, deadline, created_at) VALUES
  (1, 1, NULL, 'Homework 1', 'Prepare summary of lesson topics', DATEADD('DAY', 7, CURRENT_TIMESTAMP), CURRENT_TIMESTAMP);

INSERT INTO submission (id, assignment_id, user_id, content, attachment, score, ai_comment, created_at, graded_at) VALUES
  (1, 1, 1, 'Existing answer', NULL, 90, 'Well done', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO notice (id, title, content, priority, created_at, created_by) VALUES
  (1, 'System Maintenance', 'Platform will be updated this weekend.', 'HIGH', CURRENT_TIMESTAMP, 3);

INSERT INTO admin_settings (id, platform_name, description, contact_email, allow_registration, enable_ai, maintenance_mode, updated_at, updated_by) VALUES
  (1, '个性化学习平台', 'AI驱动的在线学习平台', '', TRUE, TRUE, FALSE, CURRENT_TIMESTAMP, 3);

INSERT INTO comment (id, course_id, user_id, content, created_at) VALUES
  (1, 1, 1, 'Very helpful lesson!', CURRENT_TIMESTAMP);

ALTER TABLE `user` ALTER COLUMN id RESTART WITH 10;
ALTER TABLE course ALTER COLUMN id RESTART WITH 10;
ALTER TABLE section ALTER COLUMN id RESTART WITH 10;
ALTER TABLE resource ALTER COLUMN id RESTART WITH 10;
ALTER TABLE enroll ALTER COLUMN id RESTART WITH 10;
ALTER TABLE progress ALTER COLUMN id RESTART WITH 10;
ALTER TABLE favorite ALTER COLUMN id RESTART WITH 10;
ALTER TABLE assignment ALTER COLUMN id RESTART WITH 10;
ALTER TABLE submission ALTER COLUMN id RESTART WITH 10;
ALTER TABLE notice ALTER COLUMN id RESTART WITH 10;
ALTER TABLE comment ALTER COLUMN id RESTART WITH 10;
ALTER TABLE classroom ALTER COLUMN id RESTART WITH 10;
ALTER TABLE class_member ALTER COLUMN id RESTART WITH 10;
