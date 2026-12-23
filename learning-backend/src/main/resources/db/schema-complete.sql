-- REFERENCE_SNAPSHOT_ONLY
-- Runtime source of truth is Flyway migrations under src/main/resources/db/migration.
-- This curated PostgreSQL snapshot is kept for review/manual bootstrap discussion and
-- must be updated after migrations, not before them.
-- ============================================================================
-- Learning Platform PostgreSQL Complete Schema
-- Generated: 2026-01-06
-- Database: learning (PostgreSQL)
-- Includes: Core Schema + pgvector Knowledge Graph
-- ============================================================================

-- ============================================================================
-- 0. EXTENSIONS (Optional - for semantic search)
-- ============================================================================
-- Uncomment the following line if pgvector is installed
-- CREATE EXTENSION IF NOT EXISTS vector;

-- ============================================================================
-- Drop existing tables (in reverse dependency order)
-- ============================================================================
DROP TABLE IF EXISTS knowledge_relation CASCADE;
DROP TABLE IF EXISTS knowledge_entity CASCADE;
DROP TABLE IF EXISTS learning_path_progress CASCADE;
DROP TABLE IF EXISTS learning_path CASCADE;
DROP TABLE IF EXISTS knowledge_point CASCADE;
DROP TABLE IF EXISTS study_session CASCADE;
DROP TABLE IF EXISTS submission CASCADE;
DROP TABLE IF EXISTS assignment_audit CASCADE;
DROP TABLE IF EXISTS assignment CASCADE;
DROP TABLE IF EXISTS progress CASCADE;
DROP TABLE IF EXISTS favorite CASCADE;
DROP TABLE IF EXISTS enroll CASCADE;
DROP TABLE IF EXISTS comment_like CASCADE;
DROP TABLE IF EXISTS comment CASCADE;
DROP TABLE IF EXISTS course_rating CASCADE;
DROP TABLE IF EXISTS notice CASCADE;
DROP TABLE IF EXISTS resource CASCADE;
DROP TABLE IF EXISTS section CASCADE;
DROP TABLE IF EXISTS class_activity_log CASCADE;
DROP TABLE IF EXISTS class_member CASCADE;
DROP TABLE IF EXISTS classroom CASCADE;
DROP TABLE IF EXISTS course_ai_profile CASCADE;
DROP TABLE IF EXISTS ai_rerank_metric CASCADE;
DROP TABLE IF EXISTS teacher_profile CASCADE;
DROP TABLE IF EXISTS user_profile CASCADE;
DROP TABLE IF EXISTS course CASCADE;
DROP TABLE IF EXISTS admin_user_status CASCADE;
DROP TABLE IF EXISTS users CASCADE;

-- ============================================================================
-- 1. USERS TABLE
-- ============================================================================
CREATE TABLE users (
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

COMMENT ON TABLE users IS '用户表';
COMMENT ON COLUMN users.role IS 'STUDENT/TEACHER/ADMIN';

-- ============================================================================
-- 1.1 ADMIN_USER_STATUS TABLE (Admin User Enable/Disable Status)
-- ============================================================================
CREATE TABLE admin_user_status (
    user_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT true,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE admin_user_status IS '管理端用户启停状态表';

-- ============================================================================
-- 2. COURSE TABLE
-- ============================================================================
CREATE TABLE course (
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

COMMENT ON TABLE course IS '课程表';
COMMENT ON COLUMN course.status IS '0=草稿, 1=已发布, 2=已归档';

-- ============================================================================
-- 3. SECTION TABLE (Course Chapters)
-- ============================================================================
CREATE TABLE section (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    title VARCHAR(255) NOT NULL,
    sort INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE section IS '课程章节表';

-- ============================================================================
-- 4. RESOURCE TABLE (Learning Materials)
-- ============================================================================
CREATE TABLE resource (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    type VARCHAR(50),
    url VARCHAR(1000),
    size BIGINT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE resource IS '课程资源表';
COMMENT ON COLUMN resource.type IS 'video/pdf/document/image/link';

-- ============================================================================
-- 5. CLASSROOM TABLE
-- ============================================================================
CREATE TABLE classroom (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    code VARCHAR(20) UNIQUE,
    description TEXT,
    teacher_id BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE classroom IS '班级表';

-- ============================================================================
-- 6. CLASS_MEMBER TABLE
-- ============================================================================
CREATE TABLE class_member (
    id BIGSERIAL PRIMARY KEY,
    class_id BIGINT NOT NULL REFERENCES classroom(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(20) DEFAULT 'STUDENT',
    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(class_id, user_id)
);

COMMENT ON TABLE class_member IS '班级成员表';

-- ============================================================================
-- 7. ENROLL TABLE (Course Enrollment)
-- ============================================================================
CREATE TABLE enroll (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, course_id)
);

COMMENT ON TABLE enroll IS '选课记录表';

-- ============================================================================
-- 8. FAVORITE TABLE
-- ============================================================================
CREATE TABLE favorite (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, course_id)
);

COMMENT ON TABLE favorite IS '收藏表';

-- ============================================================================
-- 9. PROGRESS TABLE (Learning Progress)
-- ============================================================================
CREATE TABLE progress (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    progress INTEGER DEFAULT 0,
    last_learn_at TIMESTAMP,
    UNIQUE(user_id, course_id, section_id)
);

COMMENT ON TABLE progress IS '学习进度表';
COMMENT ON COLUMN progress.progress IS '0-100 百分比';

-- ============================================================================
-- 10. STUDY_SESSION TABLE
-- ============================================================================
CREATE TABLE study_session (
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



COMMENT ON TABLE study_session IS '学习会话表';
COMMENT ON COLUMN study_session.source IS 'course/section/resource/assistant';
COMMENT ON COLUMN study_session.status IS 'ACTIVE/COMPLETED/PAUSED';

-- ============================================================================
-- 11. ASSIGNMENT TABLE
-- ============================================================================
CREATE TABLE assignment (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    class_id BIGINT REFERENCES classroom(id) ON DELETE SET NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    deadline TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE assignment IS '作业表';

-- ============================================================================
-- 12. SUBMISSION TABLE
-- ============================================================================
CREATE TABLE submission (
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

COMMENT ON TABLE submission IS '作业提交表';

-- ============================================================================
-- 13. NOTICE TABLE
-- ============================================================================
CREATE TABLE notice (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    content TEXT,
    priority VARCHAR(20) NOT NULL DEFAULT 'NORMAL',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT REFERENCES users(id)
);

COMMENT ON TABLE notice IS '公告表';

-- ============================================================================
-- 14. ADMIN_SETTINGS TABLE
-- ============================================================================
CREATE TABLE admin_settings (
    id BIGINT PRIMARY KEY,
    platform_name VARCHAR(255) NOT NULL,
    description TEXT,
    contact_email VARCHAR(255),
    allow_registration BOOLEAN NOT NULL DEFAULT TRUE,
    enable_ai BOOLEAN NOT NULL DEFAULT TRUE,
    maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT REFERENCES users(id)
);

COMMENT ON TABLE admin_settings IS '管理端系统设置表';

-- ============================================================================
-- 15. COMMENT TABLE (Course Comments)
-- ============================================================================
CREATE TABLE comment (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE comment IS '课程留言表';

CREATE TABLE comment_like (
    id BIGSERIAL PRIMARY KEY,
    comment_id BIGINT NOT NULL REFERENCES comment(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(comment_id, user_id)
);

COMMENT ON TABLE comment_like IS '评论点赞表';

-- ============================================================================
-- 16. COURSE_RATING TABLE
-- ============================================================================
CREATE TABLE course_rating (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    score INTEGER NOT NULL CHECK (score >= 1 AND score <= 5),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(course_id, user_id)
);

COMMENT ON TABLE course_rating IS '课程评分表';
COMMENT ON COLUMN course_rating.score IS '1-5星评分';

-- ============================================================================
-- 16. COURSE_AI_PROFILE TABLE
-- ============================================================================
CREATE TABLE course_ai_profile (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    enabled BOOLEAN DEFAULT true,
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

COMMENT ON TABLE course_ai_profile IS '课程 AI 助教配置表';

-- ============================================================================
-- 17. AI_RERANK_METRIC TABLE
-- ============================================================================
CREATE TABLE ai_rerank_metric (
    id BIGSERIAL PRIMARY KEY,
    teacher_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    scene VARCHAR(100),
    status VARCHAR(50),
    candidate_count INTEGER,
    returned_count INTEGER,
    adopted BOOLEAN DEFAULT false,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE ai_rerank_metric IS 'AI 重排序指标表';

-- ============================================================================
-- 18. ASSIGNMENT_AUDIT TABLE
-- ============================================================================
CREATE TABLE assignment_audit (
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
    ai_used BOOLEAN DEFAULT false,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE assignment_audit IS '作业操作审计表';

-- ============================================================================
-- 19. CLASS_ACTIVITY_LOG TABLE
-- ============================================================================
CREATE TABLE class_activity_log (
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

COMMENT ON TABLE class_activity_log IS '班级活动日志表';

-- ============================================================================
-- 20. TEACHER_PROFILE TABLE
-- ============================================================================
CREATE TABLE teacher_profile (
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

COMMENT ON TABLE teacher_profile IS '教师画像表';

-- ============================================================================
-- 21. USER_PROFILE TABLE
-- ============================================================================
CREATE TABLE user_profile (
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

COMMENT ON TABLE user_profile IS '学生画像表';

-- ============================================================================
-- 22. KNOWLEDGE_POINT TABLE (Learning Path)
-- ============================================================================
CREATE TABLE knowledge_point (
    id BIGSERIAL PRIMARY KEY,
    section_id BIGINT REFERENCES section(id) ON DELETE CASCADE,
    course_id BIGINT REFERENCES course(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    difficulty INTEGER DEFAULT 1 CHECK (difficulty >= 1 AND difficulty <= 5),
    prerequisites BIGINT[] DEFAULT '{}',
    estimated_minutes INTEGER DEFAULT 30,
    tags VARCHAR(500),
    sort INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE knowledge_point IS '知识点表';
COMMENT ON COLUMN knowledge_point.difficulty IS '难度1-5';
COMMENT ON COLUMN knowledge_point.prerequisites IS '前置知识点ID数组';

-- ============================================================================
-- 23. LEARNING_PATH TABLE
-- ============================================================================
CREATE TABLE learning_path (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    path_type VARCHAR(50) DEFAULT 'AI_RECOMMENDED',
    path_data JSONB NOT NULL,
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

COMMENT ON TABLE learning_path IS '学习路径表';
COMMENT ON COLUMN learning_path.path_type IS 'AI_RECOMMENDED/CUSTOM/DEFAULT';
COMMENT ON COLUMN learning_path.path_data IS 'JSON格式存储路径节点';
COMMENT ON COLUMN learning_path.status IS 'ACTIVE/COMPLETED/ABANDONED';

-- ============================================================================
-- 24. LEARNING_PATH_PROGRESS TABLE
-- ============================================================================
CREATE TABLE learning_path_progress (
    id BIGSERIAL PRIMARY KEY,
    path_id BIGINT NOT NULL REFERENCES learning_path(id) ON DELETE CASCADE,
    knowledge_point_id BIGINT REFERENCES knowledge_point(id) ON DELETE SET NULL,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    status VARCHAR(20) DEFAULT 'PENDING',
    score INTEGER,
    time_spent_seconds INTEGER DEFAULT 0,
    completed_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE learning_path_progress IS '路径进度表';
COMMENT ON COLUMN learning_path_progress.status IS 'PENDING/IN_PROGRESS/COMPLETED/SKIPPED';

-- ============================================================================
-- 25. KNOWLEDGE_ENTITY TABLE (Knowledge Graph)
-- ============================================================================
CREATE TABLE knowledge_entity (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    resource_id BIGINT REFERENCES resource(id) ON DELETE SET NULL,
    name VARCHAR(200) NOT NULL,
    type VARCHAR(50),  -- concept, theorem, formula, example, definition
    description TEXT,
    importance INTEGER DEFAULT 3 CHECK (importance >= 1 AND importance <= 5),
    embedding TEXT,  -- JSON字符串存储向量，如安装pgvector可改为 VECTOR(1536)
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE knowledge_entity IS '知识实体表';
COMMENT ON COLUMN knowledge_entity.type IS 'concept/theorem/formula/example/definition';
COMMENT ON COLUMN knowledge_entity.embedding IS '向量嵌入(JSON格式或VECTOR类型)';
COMMENT ON COLUMN knowledge_entity.section_id IS '绑定章节ID(可空)';
COMMENT ON COLUMN knowledge_entity.resource_id IS '绑定资源ID(可空)';

-- ============================================================================
-- 26. KNOWLEDGE_RELATION TABLE (Knowledge Graph)
-- ============================================================================
CREATE TABLE knowledge_relation (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT NOT NULL REFERENCES knowledge_entity(id) ON DELETE CASCADE,
    target_id BIGINT NOT NULL REFERENCES knowledge_entity(id) ON DELETE CASCADE,
    relation_type VARCHAR(50),  -- prerequisite, related, extends, contains
    strength DOUBLE PRECISION DEFAULT 0.5 CHECK (strength >= 0 AND strength <= 1),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE knowledge_relation IS '知识关系表';
COMMENT ON COLUMN knowledge_relation.relation_type IS 'prerequisite/related/extends/contains';
COMMENT ON COLUMN knowledge_relation.strength IS '关系强度0-1';

-- ============================================================================
-- INDEXES
-- ============================================================================
-- Core indexes
CREATE INDEX idx_course_teacher ON course(teacher_id);
CREATE INDEX idx_section_course ON section(course_id);
CREATE INDEX idx_resource_course ON resource(course_id);
CREATE INDEX idx_resource_section ON resource(section_id);
CREATE INDEX idx_classroom_teacher ON classroom(teacher_id);
CREATE INDEX idx_class_member_class ON class_member(class_id);
CREATE INDEX idx_class_member_user ON class_member(user_id);
CREATE INDEX idx_enroll_user ON enroll(user_id);
CREATE INDEX idx_enroll_course ON enroll(course_id);
CREATE INDEX idx_favorite_user ON favorite(user_id);
CREATE INDEX idx_progress_user ON progress(user_id);
CREATE INDEX idx_study_session_user ON study_session(user_id);
CREATE INDEX idx_assignment_course ON assignment(course_id);
CREATE INDEX idx_assignment_class ON assignment(class_id);
CREATE INDEX idx_submission_assignment ON submission(assignment_id);
CREATE INDEX idx_submission_user ON submission(user_id);
CREATE INDEX idx_comment_course ON comment(course_id);
CREATE INDEX idx_comment_like_comment ON comment_like(comment_id);
CREATE INDEX idx_comment_like_user ON comment_like(user_id);
CREATE INDEX idx_rating_course ON course_rating(course_id);

-- Time-based indexes
CREATE INDEX idx_assignment_deadline ON assignment(deadline);
CREATE INDEX idx_course_created ON course(created_at);
CREATE INDEX idx_notice_created ON notice(created_at DESC);
CREATE INDEX idx_study_session_start ON study_session(start_at);

-- Audit and activity indexes
CREATE INDEX idx_assignment_audit_assignment ON assignment_audit(assignment_id);
CREATE INDEX idx_assignment_audit_created ON assignment_audit(created_at);
CREATE INDEX idx_class_activity_class ON class_activity_log(class_id);
CREATE INDEX idx_class_activity_created ON class_activity_log(created_at);
CREATE INDEX idx_ai_rerank_teacher ON ai_rerank_metric(teacher_id);
CREATE INDEX idx_user_profile_user ON user_profile(user_id);
CREATE INDEX idx_teacher_profile_user ON teacher_profile(user_id);

-- Learning path indexes
CREATE INDEX idx_knowledge_point_course ON knowledge_point(course_id);
CREATE INDEX idx_knowledge_point_section ON knowledge_point(section_id);
CREATE INDEX idx_learning_path_user ON learning_path(user_id);
CREATE INDEX idx_learning_path_course ON learning_path(course_id);
CREATE INDEX idx_learning_path_progress_path ON learning_path_progress(path_id);

-- Knowledge graph indexes
CREATE INDEX idx_knowledge_entity_course ON knowledge_entity(course_id);
CREATE INDEX idx_knowledge_entity_section ON knowledge_entity(section_id);
CREATE INDEX idx_knowledge_entity_resource ON knowledge_entity(resource_id);
CREATE INDEX idx_knowledge_entity_type ON knowledge_entity(type);
CREATE INDEX idx_knowledge_entity_name ON knowledge_entity(name);
CREATE INDEX idx_knowledge_relation_source ON knowledge_relation(source_id);
CREATE INDEX idx_knowledge_relation_target ON knowledge_relation(target_id);

-- ============================================================================
-- PERFORMANCE OPTIMIZATION INDEXES
-- ============================================================================

-- Composite indexes for common query patterns
CREATE INDEX idx_enroll_user_course ON enroll(user_id, course_id);
CREATE INDEX idx_progress_user_course ON progress(user_id, course_id);
CREATE INDEX idx_favorite_user_course ON favorite(user_id, course_id);

-- Study session time range queries (analytics)
CREATE INDEX idx_study_session_user_start ON study_session(user_id, start_at DESC);
CREATE INDEX idx_study_session_course_start ON study_session(course_id, start_at DESC);

-- Assignment deadline queries
CREATE INDEX idx_assignment_class_deadline ON assignment(class_id, deadline DESC);
CREATE INDEX idx_assignment_course_deadline ON assignment(course_id, deadline DESC);

-- Submission grading queries
CREATE INDEX idx_submission_user_created ON submission(user_id, created_at DESC);

-- Notice pagination
CREATE INDEX idx_notice_paginate ON notice(id DESC, created_at DESC);

-- Learning path active status
CREATE INDEX idx_learning_path_updated ON learning_path(updated_at DESC);

-- Full-text search indexes (PostgreSQL GIN)
CREATE INDEX idx_course_title_gin ON course USING GIN (to_tsvector('simple', title));
CREATE INDEX idx_knowledge_entity_name_gin ON knowledge_entity USING GIN (to_tsvector('simple', name));

-- ============================================================================
-- PGVECTOR SETUP (Optional - uncomment if pgvector is installed)
-- ============================================================================
-- ALTER TABLE knowledge_entity ALTER COLUMN embedding TYPE VECTOR(1536) USING embedding::vector;
-- CREATE INDEX idx_knowledge_entity_embedding ON knowledge_entity USING ivfflat (embedding vector_cosine_ops) WITH (lists = 100);

-- ============================================================================
-- TEST DATA FOR ALL 26 TABLES
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. USERS (Admin, Teachers, Students)
-- Password: 123456 (BCrypt encoded)
-- ----------------------------------------------------------------------------
INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar) VALUES
('admin@learning.com', '13800000001', 'admin', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'ADMIN', '系统管理员', '/avatars/admin.png'),
('teacher1@learning.com', '13800000002', 'zhangsan', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'TEACHER', '张三老师', '/avatars/teacher1.png'),
('teacher2@learning.com', '13800000003', 'lisi', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'TEACHER', '李四老师', '/avatars/teacher2.png'),
('student1@learning.com', '13800000004', 'xiaoming', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小明', '/avatars/student1.png'),
('student2@learning.com', '13800000005', 'xiaohong', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小红', '/avatars/student2.png'),
('student3@learning.com', '13800000006', 'xiaoqiang', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小强', '/avatars/student3.png'),
('student4@learning.com', '13800000007', 'xiaoli', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小丽', '/avatars/student4.png'),
('student5@learning.com', '13800000008', 'xiaowang', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小王', '/avatars/student5.png');

-- ----------------------------------------------------------------------------
-- 2. COURSES
-- ----------------------------------------------------------------------------
INSERT INTO course (title, description, cover, tags, teacher_id, status, view_count, enroll_count) VALUES
('Python 入门到精通', '从零开始学习 Python 编程语言，涵盖基础语法、面向对象、常用库等内容。', '/covers/python.jpg', 'Python,编程,入门', 2, 1, 1520, 89),
('Java 核心技术', '深入讲解 Java 语言核心特性，包括集合框架、多线程、IO 流、网络编程等。', '/covers/java.jpg', 'Java,后端,编程', 2, 1, 2340, 156),
('Web 前端开发实战', '学习 HTML、CSS、JavaScript 以及 Vue.js 框架，构建现代化 Web 应用。', '/covers/frontend.jpg', '前端,Vue,JavaScript', 3, 1, 1890, 120),
('数据库原理与应用', '关系型数据库设计原理，SQL 语言详解，PostgreSQL 与 MySQL 实战。', '/covers/database.jpg', '数据库,SQL,PostgreSQL', 3, 1, 980, 67),
('人工智能导论', '人工智能基础概念、机器学习入门、深度学习简介以及 AI 应用场景分析。', '/covers/ai.jpg', 'AI,机器学习,深度学习', 2, 1, 3200, 210);

-- ----------------------------------------------------------------------------
-- 3. SECTIONS (Course Chapters)
-- ----------------------------------------------------------------------------
INSERT INTO section (course_id, title, sort) VALUES
(1, '第1章 Python 简介与环境搭建', 1), (1, '第2章 基础语法与数据类型', 2), (1, '第3章 流程控制语句', 3), (1, '第4章 函数与模块', 4), (1, '第5章 面向对象编程', 5),
(2, '第1章 Java 语言概述', 1), (2, '第2章 面向对象基础', 2), (2, '第3章 集合框架', 3), (2, '第4章 多线程编程', 4),
(3, '第1章 HTML 基础', 1), (3, '第2章 CSS 样式设计', 2), (3, '第3章 JavaScript 入门', 3), (3, '第4章 Vue.js 框架', 4),
(4, '第1章 数据库基础概念', 1), (4, '第2章 SQL 语言详解', 2), (4, '第3章 数据库设计规范', 3),
(5, '第1章 人工智能概述', 1), (5, '第2章 机器学习基础', 2), (5, '第3章 深度学习入门', 3), (5, '第4章 AI 应用实践', 4);

-- ----------------------------------------------------------------------------
-- 4. RESOURCES
-- ----------------------------------------------------------------------------
INSERT INTO resource (course_id, section_id, type, url, size) VALUES
(1, 1, 'video', '/resources/python/ch1-intro.mp4', 156000000),
(1, 1, 'pdf', '/resources/python/ch1-slides.pdf', 2500000),
(1, 2, 'video', '/resources/python/ch2-syntax.mp4', 189000000),
(2, 6, 'video', '/resources/java/ch1-overview.mp4', 167000000),
(3, 10, 'video', '/resources/web/ch1-html.mp4', 112000000),
(5, 17, 'video', '/resources/ai/ch1-intro.mp4', 198000000);

-- ----------------------------------------------------------------------------
-- 5. CLASSROOMS
-- ----------------------------------------------------------------------------
INSERT INTO classroom (name, code, description, teacher_id) VALUES
('2024级计算机1班', 'CS2024-01', '计算机科学与技术专业 2024 级 1 班', 2),
('2024级计算机2班', 'CS2024-02', '计算机科学与技术专业 2024 级 2 班', 2),
('2024级软件工程班', 'SE2024-01', '软件工程专业 2024 级', 3);

-- ----------------------------------------------------------------------------
-- 6. CLASS_MEMBERS
-- ----------------------------------------------------------------------------
INSERT INTO class_member (class_id, user_id, role) VALUES
(1, 4, 'STUDENT'), (1, 5, 'STUDENT'), (1, 6, 'STUDENT'),
(2, 7, 'STUDENT'), (2, 8, 'STUDENT'),
(3, 4, 'STUDENT'), (3, 5, 'STUDENT');

-- ----------------------------------------------------------------------------
-- 7. ENROLLMENTS
-- ----------------------------------------------------------------------------
INSERT INTO enroll (user_id, course_id) VALUES
(4, 1), (4, 2), (4, 5), (5, 1), (5, 3), (6, 2), (6, 4), (7, 3), (7, 5), (8, 1), (8, 4), (8, 5);

-- ----------------------------------------------------------------------------
-- 8. FAVORITES
-- ----------------------------------------------------------------------------
INSERT INTO favorite (user_id, course_id) VALUES
(4, 1), (4, 5), (5, 3), (7, 5), (8, 1), (8, 2);

-- ----------------------------------------------------------------------------
-- 9. PROGRESS
-- ----------------------------------------------------------------------------
INSERT INTO progress (user_id, course_id, section_id, progress, last_learn_at) VALUES
(4, 1, 1, 100, NOW() - INTERVAL '2 days'), (4, 1, 2, 75, NOW() - INTERVAL '1 day'),
(5, 1, 1, 100, NOW() - INTERVAL '5 days'), (5, 1, 2, 100, NOW() - INTERVAL '3 days'),
(6, 2, 6, 100, NOW() - INTERVAL '1 week'), (7, 3, 10, 80, NOW() - INTERVAL '2 days'),
(8, 5, 17, 60, NOW() - INTERVAL '4 hours');

-- ----------------------------------------------------------------------------
-- 10. STUDY_SESSIONS
-- ----------------------------------------------------------------------------
INSERT INTO study_session (user_id, course_id, section_id, source, status, start_at, end_at, duration_seconds) VALUES
(4, 1, 1, 'course', 'COMPLETED', NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days' + INTERVAL '45 minutes', 2700),
(4, 1, 2, 'course', 'COMPLETED', NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day' + INTERVAL '30 minutes', 1800),
(5, 1, 1, 'course', 'COMPLETED', NOW() - INTERVAL '5 days', NOW() - INTERVAL '5 days' + INTERVAL '1 hour', 3600),
(6, 2, 6, 'course', 'ACTIVE', NOW() - INTERVAL '30 minutes', NULL, 1800);

-- ----------------------------------------------------------------------------
-- 11. ASSIGNMENTS
-- ----------------------------------------------------------------------------
INSERT INTO assignment (course_id, class_id, title, description, deadline) VALUES
(1, 1, 'Python 基础练习', '完成课后习题 1-10，提交源代码文件。', NOW() + INTERVAL '7 days'),
(1, 1, 'Python 函数编程作业', '编写一个计算器程序。', NOW() + INTERVAL '14 days'),
(2, 1, 'Java 面向对象练习', '设计一个学生管理系统。', NOW() + INTERVAL '10 days'),
(3, 3, 'Web 页面设计', '设计一个个人主页。', NOW() + INTERVAL '5 days');

-- ----------------------------------------------------------------------------
-- 12. SUBMISSIONS
-- ----------------------------------------------------------------------------
INSERT INTO submission (assignment_id, user_id, content, score, ai_comment, graded_at) VALUES
(1, 4, '提交了 Python 基础练习代码。', 85, '代码结构清晰，命名规范。', NOW() - INTERVAL '1 day'),
(1, 5, '完成了全部练习题目。', 92, '非常优秀！逻辑严谨。', NOW() - INTERVAL '2 days'),
(3, 6, '提交了学生管理系统代码。', NULL, NULL, NULL);

-- ----------------------------------------------------------------------------
-- 13. NOTICES
-- ----------------------------------------------------------------------------
INSERT INTO notice (title, content, priority, created_by) VALUES
('2024 年秋季学期开学通知', '各位同学，2024 年秋季学期将于 9 月 1 日正式开始。', 'NORMAL', 1),
('系统维护公告', '平台将于本周六凌晨 2:00-6:00 进行系统维护。', 'HIGH', 1),
('期末考试安排', '期末考试将于 1 月 10 日开始，请查看具体安排。', 'HIGH', 2);

INSERT INTO admin_settings (
    id, platform_name, description, contact_email,
    allow_registration, enable_ai, maintenance_mode, updated_at, updated_by
) VALUES (
    1, '个性化学习平台', 'AI驱动的在线学习平台', '',
    TRUE, TRUE, FALSE, CURRENT_TIMESTAMP, 3
);

-- ----------------------------------------------------------------------------
-- 14. COMMENTS
-- ----------------------------------------------------------------------------
INSERT INTO comment (course_id, user_id, content) VALUES
(1, 4, '老师讲得非常清楚，Python 入门变得很简单！'),
(1, 5, '课程内容丰富，案例实用，强烈推荐！'),
(2, 6, 'Java 课程干货满满，期待后续更新。'),
(5, 8, 'AI 导论开阔了我的视野，对人工智能有了全新的认识。');

-- ----------------------------------------------------------------------------
-- 15. COURSE_RATINGS
-- ----------------------------------------------------------------------------
INSERT INTO course_rating (course_id, user_id, score) VALUES
(1, 4, 5), (1, 5, 5), (1, 8, 4), (2, 4, 4), (2, 6, 5), (3, 5, 5), (3, 7, 4), (5, 4, 5), (5, 7, 5), (5, 8, 5);

-- ----------------------------------------------------------------------------
-- 16. COURSE_AI_PROFILES
-- ----------------------------------------------------------------------------
INSERT INTO course_ai_profile (course_id, enabled, persona_name, tone, expertise_level, friendliness_level) VALUES
(1, true, 'Python小助手', 'friendly', 3, 4),
(2, true, 'Java导师', 'professional', 4, 3),
(5, true, 'AI智能助教', 'encouraging', 4, 5);

-- ----------------------------------------------------------------------------
-- 17. AI_RERANK_METRICS
-- ----------------------------------------------------------------------------
INSERT INTO ai_rerank_metric (teacher_id, scene, status, candidate_count, returned_count, adopted) VALUES
(2, 'assignment_rerank', 'SUCCESS', 10, 5, true),
(3, 'resource_rerank', 'SUCCESS', 8, 4, false);

-- ----------------------------------------------------------------------------
-- 18. ASSIGNMENT_AUDITS
-- ----------------------------------------------------------------------------
INSERT INTO assignment_audit (assignment_id, submission_id, operator_id, action, source, before_score, after_score, ai_used) VALUES
(1, 1, 2, 'GRADE', 'MANUAL', NULL, 85, false),
(1, 2, 2, 'GRADE', 'AI_ASSIST', NULL, 92, true);

-- ----------------------------------------------------------------------------
-- 19. CLASS_ACTIVITY_LOGS
-- ----------------------------------------------------------------------------
INSERT INTO class_activity_log (class_id, course_id, user_id, activity_type, title, summary, importance, occurred_at) VALUES
(1, 1, 4, 'ASSIGNMENT_SUBMIT', '作业提交', '小明提交了Python基础练习', 2, NOW() - INTERVAL '1 day'),
(1, 1, 2, 'ASSIGNMENT_GRADE', '作业批改', '张三老师批改了3份作业', 3, NOW() - INTERVAL '12 hours');

-- ----------------------------------------------------------------------------
-- 20. TEACHER_PROFILES
-- ----------------------------------------------------------------------------
INSERT INTO teacher_profile (user_id, total_classes, total_learners, avg_grading_delay_hours, satisfaction_score, teaching_style) VALUES
(2, 2, 120, 24.5, 4.8, '严谨专业'),
(3, 1, 45, 12.0, 4.9, '亲切友好');

-- ----------------------------------------------------------------------------
-- 21. USER_PROFILES
-- ----------------------------------------------------------------------------
INSERT INTO user_profile (user_id, total_study_seconds, completed_courses, weekly_study_seconds, streak_days, learning_style) VALUES
(4, 86400, 1, 7200, 5, 'visual'),
(5, 72000, 2, 10800, 8, 'reading'),
(6, 36000, 0, 3600, 3, 'kinesthetic'),
(7, 54000, 1, 5400, 4, 'auditory'),
(8, 28800, 0, 2400, 2, 'visual');

-- ----------------------------------------------------------------------------
-- 22. KNOWLEDGE_POINTS
-- ----------------------------------------------------------------------------
INSERT INTO knowledge_point (section_id, course_id, name, description, difficulty, estimated_minutes, sort) VALUES
(1, 1, 'Python安装配置', '安装Python解释器并配置环境变量', 1, 20, 1),
(1, 1, 'IDE选择', '选择合适的开发工具如PyCharm或VS Code', 1, 15, 2),
(2, 1, '变量与数据类型', '理解Python中的基本数据类型', 2, 45, 1),
(2, 1, '字符串操作', '字符串的常用方法和格式化', 2, 30, 2),
(17, 5, '人工智能定义', '理解AI的基本概念和发展历程', 1, 20, 1),
(18, 5, '监督学习', '理解分类和回归问题', 3, 60, 1);

-- ----------------------------------------------------------------------------
-- 23. LEARNING_PATHS
-- ----------------------------------------------------------------------------
INSERT INTO learning_path (user_id, course_id, path_type, path_data, total_points, completed_points, ai_reason, ai_confidence, status, started_at) VALUES
(4, 1, 'AI_RECOMMENDED', '{"nodes":[{"id":1,"title":"Python安装"},{"id":2,"title":"变量类型"},{"id":3,"title":"流程控制"}],"edges":[{"from":1,"to":2},{"from":2,"to":3}]}', 5, 2, '根据您的学习进度和测试结果，推荐此路径', 0.85, 'ACTIVE', NOW() - INTERVAL '7 days'),
(5, 1, 'DEFAULT', '{"nodes":[{"id":1,"title":"Chapter1"},{"id":2,"title":"Chapter2"}],"edges":[{"from":1,"to":2}]}', 5, 5, NULL, NULL, 'COMPLETED', NOW() - INTERVAL '30 days');

-- ----------------------------------------------------------------------------
-- 24. LEARNING_PATH_PROGRESS
-- ----------------------------------------------------------------------------
INSERT INTO learning_path_progress (path_id, knowledge_point_id, section_id, status, score, time_spent_seconds, completed_at) VALUES
(1, 1, 1, 'COMPLETED', 95, 1200, NOW() - INTERVAL '5 days'),
(1, 2, 1, 'COMPLETED', 88, 900, NOW() - INTERVAL '4 days'),
(1, 3, 2, 'IN_PROGRESS', NULL, 600, NULL),
(2, 1, 1, 'COMPLETED', 100, 1000, NOW() - INTERVAL '25 days');

-- ----------------------------------------------------------------------------
-- 25. KNOWLEDGE_ENTITIES (Knowledge Graph)
-- ----------------------------------------------------------------------------
INSERT INTO knowledge_entity (course_id, name, type, description, importance) VALUES
(1, 'Python', 'concept', 'Python是一种高级编程语言，具有简洁易读的语法', 5),
(1, '变量', 'concept', '用于存储数据的命名空间', 4),
(1, '数据类型', 'concept', '定义变量可以存储的数据种类', 4),
(1, '整数int', 'definition', 'Python中的整数类型，支持任意精度', 3),
(1, '字符串str', 'definition', 'Python中的文本序列类型', 3),
(1, '列表list', 'definition', 'Python中的可变有序集合', 4),
(1, '函数', 'concept', '可重用的代码块', 5),
(1, 'def关键字', 'formula', '定义函数的语法：def function_name():', 3),
(5, '人工智能', 'concept', '模拟人类智能的计算机系统', 5),
(5, '机器学习', 'concept', '从数据中自动学习规律的技术', 5),
(5, '深度学习', 'concept', '基于神经网络的机器学习方法', 4),
(5, '神经网络', 'concept', '模拟生物神经元的计算模型', 4);

-- ----------------------------------------------------------------------------
-- 26. KNOWLEDGE_RELATIONS (Knowledge Graph)
-- ----------------------------------------------------------------------------
INSERT INTO knowledge_relation (source_id, target_id, relation_type, strength) VALUES
(1, 2, 'contains', 0.9),
(1, 7, 'contains', 0.9),
(2, 3, 'related', 0.8),
(3, 4, 'contains', 0.7),
(3, 5, 'contains', 0.7),
(3, 6, 'contains', 0.7),
(7, 8, 'related', 0.6),
(9, 10, 'contains', 0.9),
(10, 11, 'extends', 0.8),
(11, 12, 'prerequisite', 0.9);

-- ============================================================================
-- VERIFICATION QUERIES
-- ============================================================================
SELECT 'Data loaded successfully!' AS status;
SELECT 'Table: users, Count: ' || COUNT(*) FROM users;
SELECT 'Table: course, Count: ' || COUNT(*) FROM course;
SELECT 'Table: section, Count: ' || COUNT(*) FROM section;
SELECT 'Table: resource, Count: ' || COUNT(*) FROM resource;
SELECT 'Table: classroom, Count: ' || COUNT(*) FROM classroom;
SELECT 'Table: class_member, Count: ' || COUNT(*) FROM class_member;
SELECT 'Table: enroll, Count: ' || COUNT(*) FROM enroll;
SELECT 'Table: favorite, Count: ' || COUNT(*) FROM favorite;
SELECT 'Table: progress, Count: ' || COUNT(*) FROM progress;
SELECT 'Table: study_session, Count: ' || COUNT(*) FROM study_session;
SELECT 'Table: assignment, Count: ' || COUNT(*) FROM assignment;
SELECT 'Table: submission, Count: ' || COUNT(*) FROM submission;
SELECT 'Table: notice, Count: ' || COUNT(*) FROM notice;
SELECT 'Table: comment, Count: ' || COUNT(*) FROM comment;
SELECT 'Table: course_rating, Count: ' || COUNT(*) FROM course_rating;
SELECT 'Table: course_ai_profile, Count: ' || COUNT(*) FROM course_ai_profile;
SELECT 'Table: ai_rerank_metric, Count: ' || COUNT(*) FROM ai_rerank_metric;
SELECT 'Table: assignment_audit, Count: ' || COUNT(*) FROM assignment_audit;
SELECT 'Table: class_activity_log, Count: ' || COUNT(*) FROM class_activity_log;
SELECT 'Table: teacher_profile, Count: ' || COUNT(*) FROM teacher_profile;
SELECT 'Table: user_profile, Count: ' || COUNT(*) FROM user_profile;
SELECT 'Table: knowledge_point, Count: ' || COUNT(*) FROM knowledge_point;
SELECT 'Table: learning_path, Count: ' || COUNT(*) FROM learning_path;
SELECT 'Table: learning_path_progress, Count: ' || COUNT(*) FROM learning_path_progress;
SELECT 'Table: knowledge_entity, Count: ' || COUNT(*) FROM knowledge_entity;
SELECT 'Table: knowledge_relation, Count: ' || COUNT(*) FROM knowledge_relation;

-- ============================================================================
-- END OF SCRIPT
-- ============================================================================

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
ALTER TABLE quiz_attempt ADD COLUMN IF NOT EXISTS feedback TEXT;
ALTER TABLE quiz_attempt ADD COLUMN IF NOT EXISTS graded_by BIGINT REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE quiz_attempt ADD COLUMN IF NOT EXISTS graded_at TIMESTAMP;

-- Keep cleanup intent in the same transaction as document deletion.
CREATE TABLE IF NOT EXISTS document_file_cleanup (
    id VARCHAR(36) PRIMARY KEY,
    file_path VARCHAR(1000) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error VARCHAR(1000),
    next_attempt_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_document_file_cleanup_due
    ON document_file_cleanup(next_attempt_at, id);
