-- ============================================================================
-- Learning Platform PostgreSQL Schema and Test Data
-- Generated: 2025-12-25
-- Database: learning (PostgreSQL)
-- ============================================================================

-- Drop existing tables (in reverse dependency order)
DROP TABLE IF EXISTS study_session CASCADE;
DROP TABLE IF EXISTS submission CASCADE;
DROP TABLE IF EXISTS assignment CASCADE;
DROP TABLE IF EXISTS progress CASCADE;
DROP TABLE IF EXISTS favorite CASCADE;
DROP TABLE IF EXISTS enroll CASCADE;
DROP TABLE IF EXISTS comment CASCADE;
DROP TABLE IF EXISTS notice CASCADE;
DROP TABLE IF EXISTS resource CASCADE;
DROP TABLE IF EXISTS section CASCADE;
DROP TABLE IF EXISTS class_member CASCADE;
DROP TABLE IF EXISTS classroom CASCADE;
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
-- 16. COURSE_RATING TABLE (Course Ratings)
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
-- 16. COURSE_AI_PROFILE TABLE (AI Assistant Configuration)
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
COMMENT ON COLUMN course_ai_profile.persona_name IS 'AI 助教名称';
COMMENT ON COLUMN course_ai_profile.tone IS '回复语气风格';
COMMENT ON COLUMN course_ai_profile.expertise_level IS '专业程度 1-5';
COMMENT ON COLUMN course_ai_profile.friendliness_level IS '友好程度 1-5';

-- ============================================================================
-- 17. AI_RERANK_METRIC TABLE (AI Reranking Analytics)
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
-- 18. ASSIGNMENT_AUDIT TABLE (Assignment Audit Log)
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
-- 19. CLASS_ACTIVITY_LOG TABLE (Class Activity Stream)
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
-- 20. TEACHER_PROFILE TABLE (Teacher Analytics Profile)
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
-- 21. USER_PROFILE TABLE (Student Analytics Profile)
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
-- KNOWLEDGE_POINT TABLE (for Learning Path)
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
-- LEARNING_PATH TABLE (AI Recommended Paths)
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
-- LEARNING_PATH_PROGRESS TABLE (Path Node Progress)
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
-- INDEXES
-- ============================================================================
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

-- Additional indexes for time-based queries (2026-01-03)
CREATE INDEX idx_assignment_deadline ON assignment(deadline);
CREATE INDEX idx_course_created ON course(created_at);
CREATE INDEX idx_notice_created ON notice(created_at DESC);
CREATE INDEX idx_study_session_start ON study_session(start_at);

-- Indexes for new tables
CREATE INDEX idx_assignment_audit_assignment ON assignment_audit(assignment_id);
CREATE INDEX idx_assignment_audit_created ON assignment_audit(created_at);
CREATE INDEX idx_class_activity_class ON class_activity_log(class_id);
CREATE INDEX idx_class_activity_created ON class_activity_log(created_at);
CREATE INDEX idx_ai_rerank_teacher ON ai_rerank_metric(teacher_id);
CREATE INDEX idx_user_profile_user ON user_profile(user_id);
CREATE INDEX idx_teacher_profile_user ON teacher_profile(user_id);

-- ============================================================================
-- TEST DATA
-- ============================================================================

-- ----------------------------------------------------------------------------
-- Users (3 roles: Admin, Teachers, Students)
-- ----------------------------------------------------------------------------
INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar) VALUES
-- Admin
('admin@learning.com', '13800000001', 'admin', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'ADMIN', '系统管理员', '/avatars/admin.png'),
-- Teachers
('teacher1@learning.com', '13800000002', 'zhangsan', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'TEACHER', '张三老师', '/avatars/teacher1.png'),
('teacher2@learning.com', '13800000003', 'lisi', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'TEACHER', '李四老师', '/avatars/teacher2.png'),
-- Students
('student1@learning.com', '13800000004', 'xiaoming', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小明', '/avatars/student1.png'),
('student2@learning.com', '13800000005', 'xiaohong', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小红', '/avatars/student2.png'),
('student3@learning.com', '13800000006', 'xiaoqiang', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小强', '/avatars/student3.png'),
('student4@learning.com', '13800000007', 'xiaoli', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小丽', '/avatars/student4.png'),
('student5@learning.com', '13800000008', 'xiaowang', '$2a$10$N9qo8uLOickgx2ZMRZoMyz1.4FzU7LlB8Hvc2vmTqGwlNnAJYz4e6', 'STUDENT', '小王', '/avatars/student5.png');

-- ----------------------------------------------------------------------------
-- Courses (by Teacher 1 and Teacher 2)
-- ----------------------------------------------------------------------------
INSERT INTO course (title, description, cover, tags, teacher_id, status, view_count, enroll_count) VALUES
('Python 入门到精通', '从零开始学习 Python 编程语言，涵盖基础语法、面向对象、常用库等内容。适合编程初学者。', '/covers/python.jpg', 'Python,编程,入门', 2, 1, 1520, 89),
('Java 核心技术', '深入讲解 Java 语言核心特性，包括集合框架、多线程、IO 流、网络编程等。', '/covers/java.jpg', 'Java,后端,编程', 2, 1, 2340, 156),
('Web 前端开发实战', '学习 HTML、CSS、JavaScript 以及 Vue.js 框架，构建现代化 Web 应用。', '/covers/frontend.jpg', '前端,Vue,JavaScript', 3, 1, 1890, 120),
('数据库原理与应用', '关系型数据库设计原理，SQL 语言详解，PostgreSQL 与 MySQL 实战。', '/covers/database.jpg', '数据库,SQL,PostgreSQL', 3, 1, 980, 67),
('人工智能导论', '人工智能基础概念、机器学习入门、深度学习简介以及 AI 应用场景分析。', '/covers/ai.jpg', 'AI,机器学习,深度学习', 2, 1, 3200, 210),
('软件工程实践', '软件开发全流程：需求分析、系统设计、编码实现、测试与部署。', '/covers/software.jpg', '软件工程,开发流程,敏捷', 3, 0, 450, 32);

-- ----------------------------------------------------------------------------
-- Sections (Chapters for each course)
-- ----------------------------------------------------------------------------
-- Python 课程章节
INSERT INTO section (course_id, title, sort) VALUES
(1, '第1章 Python 简介与环境搭建', 1),
(1, '第2章 基础语法与数据类型', 2),
(1, '第3章 流程控制语句', 3),
(1, '第4章 函数与模块', 4),
(1, '第5章 面向对象编程', 5);

-- Java 课程章节
INSERT INTO section (course_id, title, sort) VALUES
(2, '第1章 Java 语言概述', 1),
(2, '第2章 面向对象基础', 2),
(2, '第3章 集合框架', 3),
(2, '第4章 多线程编程', 4);

-- Web 前端课程章节
INSERT INTO section (course_id, title, sort) VALUES
(3, '第1章 HTML 基础', 1),
(3, '第2章 CSS 样式设计', 2),
(3, '第3章 JavaScript 入门', 3),
(3, '第4章 Vue.js 框架', 4);

-- 数据库课程章节
INSERT INTO section (course_id, title, sort) VALUES
(4, '第1章 数据库基础概念', 1),
(4, '第2章 SQL 语言详解', 2),
(4, '第3章 数据库设计规范', 3);

-- AI 课程章节
INSERT INTO section (course_id, title, sort) VALUES
(5, '第1章 人工智能概述', 1),
(5, '第2章 机器学习基础', 2),
(5, '第3章 深度学习入门', 3),
(5, '第4章 AI 应用实践', 4);

-- ----------------------------------------------------------------------------
-- Resources (Learning materials)
-- ----------------------------------------------------------------------------
INSERT INTO resource (course_id, section_id, type, url, size) VALUES
(1, 1, 'video', '/resources/python/ch1-intro.mp4', 156000000),
(1, 1, 'pdf', '/resources/python/ch1-slides.pdf', 2500000),
(1, 2, 'video', '/resources/python/ch2-syntax.mp4', 189000000),
(1, 3, 'video', '/resources/python/ch3-control.mp4', 145000000),
(2, 6, 'video', '/resources/java/ch1-overview.mp4', 167000000),
(2, 7, 'video', '/resources/java/ch2-oop.mp4', 234000000),
(3, 10, 'video', '/resources/web/ch1-html.mp4', 112000000),
(3, 11, 'video', '/resources/web/ch2-css.mp4', 145000000),
(5, 17, 'video', '/resources/ai/ch1-intro.mp4', 198000000),
(5, 18, 'pdf', '/resources/ai/ch2-ml-slides.pdf', 5600000);

-- ----------------------------------------------------------------------------
-- Classrooms
-- ----------------------------------------------------------------------------
INSERT INTO classroom (name, code, description, teacher_id) VALUES
('2024级计算机1班', 'CS2024-01', '计算机科学与技术专业 2024 级 1 班', 2),
('2024级计算机2班', 'CS2024-02', '计算机科学与技术专业 2024 级 2 班', 2),
('2024级软件工程班', 'SE2024-01', '软件工程专业 2024 级', 3);

-- ----------------------------------------------------------------------------
-- Class Members
-- ----------------------------------------------------------------------------
INSERT INTO class_member (class_id, user_id, role) VALUES
(1, 4, 'STUDENT'),
(1, 5, 'STUDENT'),
(1, 6, 'STUDENT'),
(2, 7, 'STUDENT'),
(2, 8, 'STUDENT'),
(3, 4, 'STUDENT'),
(3, 5, 'STUDENT');

-- ----------------------------------------------------------------------------
-- Enrollments
-- ----------------------------------------------------------------------------
INSERT INTO enroll (user_id, course_id) VALUES
(4, 1), (4, 2), (4, 5),
(5, 1), (5, 3),
(6, 2), (6, 4),
(7, 3), (7, 5),
(8, 1), (8, 4), (8, 5);

-- ----------------------------------------------------------------------------
-- Progress
-- ----------------------------------------------------------------------------
INSERT INTO progress (user_id, course_id, section_id, progress, last_learn_at) VALUES
(4, 1, 1, 100, NOW() - INTERVAL '2 days'),
(4, 1, 2, 75, NOW() - INTERVAL '1 day'),
(4, 2, 6, 50, NOW() - INTERVAL '3 hours'),
(5, 1, 1, 100, NOW() - INTERVAL '5 days'),
(5, 1, 2, 100, NOW() - INTERVAL '3 days'),
(5, 1, 3, 30, NOW() - INTERVAL '1 day'),
(6, 2, 6, 100, NOW() - INTERVAL '1 week'),
(7, 3, 10, 80, NOW() - INTERVAL '2 days'),
(8, 5, 17, 60, NOW() - INTERVAL '4 hours');

-- ----------------------------------------------------------------------------
-- Favorites
-- ----------------------------------------------------------------------------
INSERT INTO favorite (user_id, course_id) VALUES
(4, 1), (4, 5),
(5, 3),
(7, 5),
(8, 1), (8, 2);

-- ----------------------------------------------------------------------------
-- Study Sessions
-- ----------------------------------------------------------------------------
INSERT INTO study_session (user_id, course_id, section_id, source, status, start_at, end_at, duration_seconds) VALUES
(4, 1, 1, 'course', 'COMPLETED', NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days' + INTERVAL '45 minutes', 2700),
(4, 1, 2, 'course', 'COMPLETED', NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day' + INTERVAL '30 minutes', 1800),
(5, 1, 1, 'course', 'COMPLETED', NOW() - INTERVAL '5 days', NOW() - INTERVAL '5 days' + INTERVAL '1 hour', 3600),
(6, 2, 6, 'course', 'ACTIVE', NOW() - INTERVAL '30 minutes', NULL, 1800),
(7, 3, 10, 'course', 'COMPLETED', NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days' + INTERVAL '50 minutes', 3000);

-- ----------------------------------------------------------------------------
-- Assignments
-- ----------------------------------------------------------------------------
INSERT INTO assignment (course_id, class_id, title, description, deadline) VALUES
(1, 1, 'Python 基础练习', '完成课后习题 1-10，提交 Python 源代码文件。', NOW() + INTERVAL '7 days'),
(1, 1, 'Python 函数编程作业', '编写一个计算器程序，支持加减乘除运算。', NOW() + INTERVAL '14 days'),
(2, 1, 'Java 面向对象练习', '设计一个学生管理系统，包含学生类、课程类。', NOW() + INTERVAL '10 days'),
(3, 3, 'Web 页面设计', '使用 HTML 和 CSS 设计一个个人主页。', NOW() + INTERVAL '5 days'),
(5, 2, 'AI 概念报告', '撰写一篇关于人工智能应用场景的分析报告。', NOW() + INTERVAL '21 days');

-- ----------------------------------------------------------------------------
-- Submissions
-- ----------------------------------------------------------------------------
INSERT INTO submission (assignment_id, user_id, content, score, ai_comment, graded_at) VALUES
(1, 4, '提交了 Python 基础练习代码，包含 10 道习题的解答。', 85, '代码结构清晰，命名规范。建议优化第 7 题的循环逻辑。', NOW() - INTERVAL '1 day'),
(1, 5, '完成了全部练习题目。', 92, '非常优秀！代码风格良好，逻辑严谨。', NOW() - INTERVAL '2 days'),
(3, 6, '提交了学生管理系统代码。', NULL, NULL, NULL),
(4, 4, '个人主页设计，包含首页、关于我、联系方式三个页面。', 88, '页面设计美观，响应式布局做得不错。', NOW() - INTERVAL '12 hours');

-- ----------------------------------------------------------------------------
-- Notices
-- ----------------------------------------------------------------------------
INSERT INTO notice (title, content, priority, created_by) VALUES
('2024 年秋季学期开学通知', '各位同学，2024 年秋季学期将于 9 月 1 日正式开始，请提前做好准备。', 'NORMAL', 1),
('系统维护公告', '平台将于本周六凌晨 2:00-6:00 进行系统维护，届时服务将暂停。', 'HIGH', 1),
('期末考试安排', '期末考试将于 1 月 10 日开始，请各位同学查看具体考试安排。', 'HIGH', 2);

INSERT INTO admin_settings (
    id, platform_name, description, contact_email,
    allow_registration, enable_ai, maintenance_mode, updated_at, updated_by
) VALUES (
    1, '个性化学习平台', 'AI驱动的在线学习平台', '',
    TRUE, TRUE, FALSE, CURRENT_TIMESTAMP, 3
);

-- ----------------------------------------------------------------------------
-- Comments
-- ----------------------------------------------------------------------------
INSERT INTO comment (course_id, user_id, content) VALUES
(1, 4, '老师讲得非常清楚，Python 入门变得很简单！'),
(1, 5, '课程内容丰富，案例实用，强烈推荐！'),
(2, 6, 'Java 课程干货满满，期待后续更新。'),
(3, 7, '前端开发真的很有意思，Vue.js 太强了！'),
(5, 8, 'AI 导论开阔了我的视野，对人工智能有了全新的认识。'),
(5, 4, '机器学习部分讲得很通俗易懂，赞！');

-- ============================================================================
-- END OF SCRIPT
-- ============================================================================

-- 验证数据
SELECT '用户数量: ' || COUNT(*) FROM users;
SELECT '课程数量: ' || COUNT(*) FROM course;
SELECT '班级数量: ' || COUNT(*) FROM classroom;
SELECT '选课记录数: ' || COUNT(*) FROM enroll;
SELECT '作业数量: ' || COUNT(*) FROM assignment;
SELECT '提交数量: ' || COUNT(*) FROM submission;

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
