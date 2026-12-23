-- DERIVED_REFERENCE_ONLY
-- Runtime source of truth is Flyway migrations under src/main/resources/db/migration.
-- This file is a consolidated PostgreSQL snapshot for audit/manual inspection and
-- should be refreshed after migration changes instead of treated as the primary source.
-- ============================================================================
-- Learning Platform PostgreSQL Complete Schema (Consolidated)
-- Generated: 2026-02-05
-- Database: learning (PostgreSQL + pgvector)
-- 
-- 包含:
--   - 核心业务表 (27张)
--   - pgvector RAG 表 (4张)
--   - 功能增强表: 视频进度、错题本、成就系统、讨论增强、播客、通知 (7张)
-- ============================================================================

-- ============================================================================
-- 0. EXTENSIONS
-- ============================================================================
CREATE EXTENSION IF NOT EXISTS vector;

-- ============================================================================
-- 1. DROP EXISTING TABLES (按依赖顺序)
-- ============================================================================
DROP TABLE IF EXISTS notification CASCADE;
DROP TABLE IF EXISTS comment_like CASCADE;
DROP TABLE IF EXISTS user_achievement CASCADE;
DROP TABLE IF EXISTS achievement CASCADE;
DROP TABLE IF EXISTS wrong_question CASCADE;
DROP TABLE IF EXISTS video_progress CASCADE;
DROP TABLE IF EXISTS podcast CASCADE;
DROP TABLE IF EXISTS document_chunk_embedding CASCADE;
DROP TABLE IF EXISTS document_chunk CASCADE;
DROP TABLE IF EXISTS document CASCADE;
DROP TABLE IF EXISTS qa_chunk CASCADE;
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
-- PART A: 核心业务表 (26张)
-- ============================================================================

-- 1. 用户表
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

-- 1.1 管理端用户状态表
CREATE TABLE admin_user_status (
    user_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT true,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE admin_user_status IS '管理端用户启停状态表';

-- 2. 课程表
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

-- 3. 章节表
CREATE TABLE section (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    title VARCHAR(255) NOT NULL,
    sort INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE section IS '课程章节表';

-- 4. 资源表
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

-- 5. 班级表
CREATE TABLE classroom (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    code VARCHAR(20) UNIQUE,
    description TEXT,
    teacher_id BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE classroom IS '班级表';

-- 6. 班级成员表
CREATE TABLE class_member (
    id BIGSERIAL PRIMARY KEY,
    class_id BIGINT NOT NULL REFERENCES classroom(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(20) DEFAULT 'STUDENT',
    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(class_id, user_id)
);
COMMENT ON TABLE class_member IS '班级成员表';

-- 7. 选课记录表
CREATE TABLE enroll (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, course_id)
);
COMMENT ON TABLE enroll IS '选课记录表';

-- 8. 收藏表
CREATE TABLE favorite (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, course_id)
);
COMMENT ON TABLE favorite IS '收藏表';

-- 9. 学习进度表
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

-- 10. 学习会话表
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

-- 11. 作业表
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

-- 12. 作业提交表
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

-- 13. 公告表
CREATE TABLE notice (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    content TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT REFERENCES users(id)
);
COMMENT ON TABLE notice IS '公告表';

-- 14. 评论表 (含讨论增强字段)
CREATE TABLE comment (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    chapter_id BIGINT,
    parent_id BIGINT REFERENCES comment(id),
    likes INT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE comment IS '课程留言/讨论表';

-- 15. 课程评分表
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

-- 16. 课程AI配置表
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

-- 17. AI重排序指标表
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

-- 18. 作业审计表
CREATE TABLE assignment_audit (
    id BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT REFERENCES assignment(id) ON DELETE CASCADE,
    submission_id BIGINT REFERENCES submission(id) ON DELETE SET NULL,
    operator_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    action VARCHAR(50),
    source VARCHAR(50),
    before_score DECIMAL(5,2),
    after_score DECIMAL(5,2),
    before_state TEXT,
    after_state TEXT,
    message TEXT,
    ai_used BOOLEAN DEFAULT false,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE assignment_audit IS '作业操作审计表';

-- 19. 班级活动日志表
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

-- 20. 教师画像表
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

-- 21. 学生画像表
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

-- 22. 知识点表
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

-- 23. 学习路径表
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

-- 24. 路径进度表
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

-- 25. 知识实体表
CREATE TABLE knowledge_entity (
    id BIGSERIAL PRIMARY KEY,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
    resource_id BIGINT REFERENCES resource(id) ON DELETE SET NULL,
    name VARCHAR(200) NOT NULL,
    type VARCHAR(50),
    description TEXT,
    importance INTEGER DEFAULT 3 CHECK (importance >= 1 AND importance <= 5),
    embedding TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE knowledge_entity IS '知识实体表';

-- 26. 知识关系表
CREATE TABLE knowledge_relation (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT NOT NULL REFERENCES knowledge_entity(id) ON DELETE CASCADE,
    target_id BIGINT NOT NULL REFERENCES knowledge_entity(id) ON DELETE CASCADE,
    relation_type VARCHAR(50),
    strength DOUBLE PRECISION DEFAULT 0.5 CHECK (strength >= 0 AND strength <= 1),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE knowledge_relation IS '知识关系表';

-- ============================================================================
-- PART B: pgvector RAG 表 (4张)
-- ============================================================================

-- 27. QA分块表
CREATE TABLE qa_chunk (
    id BIGSERIAL PRIMARY KEY,
    source VARCHAR(64) NOT NULL,
    owner_id BIGINT,
    course_id BIGINT,
    class_id BIGINT,
    visibility VARCHAR(32) DEFAULT 'course',
    content TEXT NOT NULL,
    embedding VECTOR(1536) NOT NULL,
    meta JSONB,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE qa_chunk IS 'RAG QA分块表';

-- 28. 文档表
CREATE TABLE document (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT,
    course_id BIGINT,
    class_id BIGINT,
    visibility VARCHAR(32) DEFAULT 'course',
    file_name TEXT,
    file_type VARCHAR(16),
    file_url TEXT,
    file_path TEXT,
    status VARCHAR(16) DEFAULT 'PENDING',
    chunk_count INT DEFAULT 0,
    upload_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE document IS '文档表';

-- 29. 文档分块表
CREATE TABLE document_chunk (
    id BIGSERIAL PRIMARY KEY,
    document_id BIGINT NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    chunk_index INT NOT NULL,
    page_no INT,
    content TEXT NOT NULL
);
COMMENT ON TABLE document_chunk IS '文档分块表';

-- 30. 文档分块向量表
CREATE TABLE document_chunk_embedding (
    id BIGSERIAL PRIMARY KEY,
    chunk_id BIGINT NOT NULL REFERENCES document_chunk(id) ON DELETE CASCADE,
    embedding VECTOR(1536) NOT NULL,
    subject VARCHAR(64),
    grade VARCHAR(32),
    tags TEXT
);
COMMENT ON TABLE document_chunk_embedding IS '文档分块向量表';

-- ============================================================================
-- PART C: 功能增强表 (7张)
-- ============================================================================

-- 31. 视频播放进度表
CREATE TABLE video_progress (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    resource_id BIGINT NOT NULL,
    course_id BIGINT,
    play_position DECIMAL(10,2),
    duration DECIMAL(10,2),
    completed BOOLEAN DEFAULT FALSE,
    updated_at TIMESTAMP DEFAULT NOW(),
    UNIQUE(user_id, resource_id)
);
COMMENT ON TABLE video_progress IS '视频播放进度记录';

-- 32. 错题本表
CREATE TABLE wrong_question (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT,
    assignment_id BIGINT,
    question_content TEXT NOT NULL,
    correct_answer TEXT,
    user_answer TEXT,
    explanation TEXT,
    mastered BOOLEAN DEFAULT FALSE,
    review_count INT DEFAULT 0,
    created_at TIMESTAMP DEFAULT NOW(),
    last_reviewed_at TIMESTAMP
);
COMMENT ON TABLE wrong_question IS '错题本记录';

-- 33. 成就定义表
CREATE TABLE achievement (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(50) UNIQUE NOT NULL,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    icon VARCHAR(100),
    category VARCHAR(30) NOT NULL,
    threshold INT DEFAULT 1,
    rarity VARCHAR(20) DEFAULT 'common',
    points INT DEFAULT 10
);
COMMENT ON TABLE achievement IS '成就定义表';

-- 34. 用户成就记录表
CREATE TABLE user_achievement (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    achievement_id BIGINT NOT NULL REFERENCES achievement(id),
    progress INT DEFAULT 0,
    unlocked BOOLEAN DEFAULT FALSE,
    unlocked_at TIMESTAMP,
    UNIQUE(user_id, achievement_id)
);
COMMENT ON TABLE user_achievement IS '用户成就记录表';

-- 35. 评论点赞表
CREATE TABLE comment_like (
    id BIGSERIAL PRIMARY KEY,
    comment_id BIGINT NOT NULL REFERENCES comment(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(comment_id, user_id)
);
COMMENT ON TABLE comment_like IS '评论点赞记录表';

-- 36. 播客表
CREATE TABLE podcast (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    course_id BIGINT,
    section_id BIGINT,
    title VARCHAR(255) NOT NULL,
    script TEXT,
    audio_url VARCHAR(512),
    status VARCHAR(50) DEFAULT 'pending',
    duration_seconds INT,
    review_comment TEXT,
    reviewed_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE podcast IS '播客表';

-- 37. 通知历史表
CREATE TABLE notification (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type VARCHAR(50) NOT NULL DEFAULT 'SYSTEM',
    title VARCHAR(255) NOT NULL,
    content TEXT,
    link VARCHAR(500),
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at TIMESTAMP
);
COMMENT ON TABLE notification IS '用户通知历史表';
COMMENT ON COLUMN notification.type IS '通知类型: SYSTEM, COURSE, ASSIGNMENT, CLASS, AI';
COMMENT ON COLUMN notification.is_read IS '是否已读';

-- ============================================================================
-- PART D: 索引
-- ============================================================================

-- 核心业务索引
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
CREATE INDEX idx_comment_parent ON comment(parent_id);
CREATE INDEX idx_comment_chapter ON comment(chapter_id);
CREATE INDEX idx_rating_course ON course_rating(course_id);
CREATE INDEX idx_assignment_deadline ON assignment(deadline);
CREATE INDEX idx_course_created ON course(created_at);
CREATE INDEX idx_notice_created ON notice(created_at DESC);
CREATE INDEX idx_study_session_start ON study_session(start_at);
CREATE INDEX idx_assignment_audit_assignment ON assignment_audit(assignment_id);
CREATE INDEX idx_class_activity_class ON class_activity_log(class_id);
CREATE INDEX idx_user_profile_user ON user_profile(user_id);
CREATE INDEX idx_teacher_profile_user ON teacher_profile(user_id);
CREATE INDEX idx_knowledge_point_course ON knowledge_point(course_id);
CREATE INDEX idx_learning_path_user ON learning_path(user_id);
CREATE INDEX idx_learning_path_course ON learning_path(course_id);
CREATE INDEX idx_learning_path_progress_path ON learning_path_progress(path_id);
CREATE INDEX idx_knowledge_entity_course ON knowledge_entity(course_id);
CREATE INDEX idx_knowledge_entity_section ON knowledge_entity(section_id);
CREATE INDEX idx_knowledge_entity_resource ON knowledge_entity(resource_id);
CREATE INDEX idx_knowledge_entity_type ON knowledge_entity(type);
CREATE UNIQUE INDEX uq_knowledge_entity_scope_name
    ON knowledge_entity(course_id, COALESCE(section_id, -1), COALESCE(resource_id, -1), LOWER(name));
CREATE INDEX idx_knowledge_relation_source ON knowledge_relation(source_id);
CREATE INDEX idx_knowledge_relation_target ON knowledge_relation(target_id);
CREATE UNIQUE INDEX uq_knowledge_relation_pair
    ON knowledge_relation(source_id, target_id, COALESCE(relation_type, ''));

-- RAG 索引
CREATE INDEX idx_document_user ON document(user_id, upload_time);
CREATE INDEX idx_document_course ON document(course_id, upload_time);
CREATE INDEX idx_document_chunk_doc ON document_chunk(document_id);

-- 功能增强索引
CREATE INDEX idx_video_progress_user ON video_progress(user_id);
CREATE INDEX idx_video_progress_resource ON video_progress(resource_id);
CREATE INDEX idx_video_progress_course ON video_progress(course_id);
CREATE INDEX idx_wrong_question_user ON wrong_question(user_id);
CREATE INDEX idx_wrong_question_course ON wrong_question(course_id);
CREATE INDEX idx_wrong_question_mastered ON wrong_question(user_id, mastered);
CREATE INDEX idx_user_achievement_user ON user_achievement(user_id);
CREATE INDEX idx_user_achievement_unlocked ON user_achievement(user_id, unlocked);
CREATE INDEX idx_comment_like_user ON comment_like(user_id);
CREATE INDEX idx_podcast_user_id ON podcast(user_id);
CREATE INDEX idx_podcast_course_id ON podcast(course_id);
CREATE INDEX idx_podcast_status ON podcast(status);
CREATE INDEX idx_notification_user_id ON notification(user_id);
CREATE INDEX idx_notification_user_read ON notification(user_id, is_read);
CREATE INDEX idx_notification_created_at ON notification(created_at DESC);

-- 复合索引 (性能优化)
CREATE INDEX idx_enroll_user_course ON enroll(user_id, course_id);
CREATE INDEX idx_progress_user_course ON progress(user_id, course_id);
CREATE INDEX idx_study_session_user_start ON study_session(user_id, start_at DESC);

-- 全文搜索索引
CREATE INDEX idx_course_title_gin ON course USING GIN (to_tsvector('simple', title));
CREATE INDEX idx_knowledge_entity_name_gin ON knowledge_entity USING GIN (to_tsvector('simple', name));

-- ============================================================================
-- PART E: 预设数据 - 成就
-- ============================================================================
INSERT INTO achievement (code, name, description, icon, category, threshold, rarity, points) VALUES
-- 学习时长
('study_1h', '初露锋芒', '累计学习满1小时', 'clock', 'learning', 60, 'common', 10),
('study_10h', '勤奋学者', '累计学习满10小时', 'clock', 'learning', 600, 'common', 50),
('study_50h', '学习达人', '累计学习满50小时', 'clock', 'learning', 3000, 'rare', 200),
('study_100h', '学霸', '累计学习满100小时', 'clock', 'learning', 6000, 'epic', 500),
('study_500h', '学神', '累计学习满500小时', 'clock', 'learning', 30000, 'legendary', 2000),
-- 连续学习
('streak_3', '小试牛刀', '连续学习3天', 'flame', 'streak', 3, 'common', 20),
('streak_7', '坚持不懈', '连续学习7天', 'flame', 'streak', 7, 'common', 50),
('streak_30', '持之以恒', '连续学习30天', 'flame', 'streak', 30, 'rare', 200),
('streak_100', '百日精进', '连续学习100天', 'flame', 'streak', 100, 'epic', 800),
('streak_365', '全年无休', '连续学习365天', 'flame', 'streak', 365, 'legendary', 3000),
-- 课程完成
('course_1', '开门红', '完成1门课程', 'book', 'course', 1, 'common', 30),
('course_5', '学无止境', '完成5门课程', 'book', 'course', 5, 'rare', 150),
('course_10', '博学多才', '完成10门课程', 'book', 'course', 10, 'epic', 400),
-- 社交
('comment_10', '乐于分享', '发表10条评论', 'message-circle', 'social', 10, 'common', 20),
('comment_50', '社区之星', '发表50条评论', 'message-circle', 'social', 50, 'rare', 100),
('like_100', '人气王', '获得100个点赞', 'heart', 'social', 100, 'epic', 300)
ON CONFLICT (code) DO NOTHING;

-- ============================================================================
-- VERIFICATION
-- ============================================================================
SELECT '✅ Schema created successfully!' AS status;
SELECT 'Total tables: 37' AS info;

-- ============================================================================
-- END OF SCRIPT
-- ============================================================================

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
