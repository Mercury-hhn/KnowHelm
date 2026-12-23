-- LEGACY_REFERENCE_ONLY
-- Runtime source of truth is Flyway migrations under src/main/resources/db/migration.
-- This MySQL schema is kept only as a historical compatibility reference and must not
-- be used as the canonical schema when evolving the PostgreSQL application.
-- ------------------------------------------------------------
--  Database schema for "Learning Hub" (MySQL 8.0+)
--  Usage:
--      mysql -uroot -p < schema.sql
-- ------------------------------------------------------------

DROP DATABASE IF EXISTS learning;
CREATE DATABASE learning CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE learning;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS comment;
DROP TABLE IF EXISTS notice;
DROP TABLE IF EXISTS ai_rerank_metric;
DROP TABLE IF EXISTS teacher_profile;
DROP TABLE IF EXISTS user_profile;
DROP TABLE IF EXISTS study_session;
DROP TABLE IF EXISTS progress;
DROP TABLE IF EXISTS favorite;
DROP TABLE IF EXISTS enroll;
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
DROP TABLE IF EXISTS `user`;
SET FOREIGN_KEY_CHECKS = 1;

-- ----------------------------
-- Table `user`
-- ----------------------------
CREATE TABLE `user` (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    email         VARCHAR(120) UNIQUE,
    phone         VARCHAR(20) UNIQUE,
    username      VARCHAR(50) NOT NULL UNIQUE,
    password_hash VARCHAR(200),
    role          ENUM ('PENDING', 'STUDENT', 'TEACHER', 'ADMIN') NOT NULL DEFAULT 'PENDING',
    nickname      VARCHAR(60),
    avatar        VARCHAR(255),
    created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

-- ----------------------------
-- Table `course`
-- ----------------------------
CREATE TABLE course (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    title        VARCHAR(160) NOT NULL,
    description  TEXT,
    cover        VARCHAR(255),
    tags         VARCHAR(255),
    teacher_id   BIGINT       NOT NULL,
    status       TINYINT      NOT NULL DEFAULT 1,
    view_count   INT          NOT NULL DEFAULT 0,
    enroll_count INT          NOT NULL DEFAULT 0,
    created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_course_teacher ON course (teacher_id);

-- ----------------------------
-- Table `course_ai_profile`
-- ----------------------------
CREATE TABLE course_ai_profile (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id            BIGINT       NOT NULL UNIQUE,
    enabled              TINYINT(1)   NOT NULL DEFAULT 0,
    persona_name         VARCHAR(120),
    persona_description  TEXT,
    tone                 VARCHAR(60),
    expertise_level      TINYINT,
    friendliness_level   TINYINT,
    citation_preference  TINYINT,
    knowledge_outline    TEXT,
    response_guidelines  TEXT,
    sample_questions     TEXT,
    created_at           TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_course_ai_profile_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

-- ----------------------------
-- Table `section`
-- ----------------------------
CREATE TABLE section (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id  BIGINT       NOT NULL,
    title      VARCHAR(160) NOT NULL,
    sort       INT          NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_section_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_section_course ON section (course_id);

-- ----------------------------
-- Table `resource`
-- ----------------------------
CREATE TABLE resource (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id  BIGINT       NOT NULL,
    section_id BIGINT,
    type       ENUM ('video', 'document', 'pdf', 'docx', 'png', 'jpg', 'audio', 'link', 'quiz') NOT NULL,
    title      VARCHAR(180) NOT NULL,
    url        VARCHAR(255) NOT NULL,
    size       BIGINT       NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_resource_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE,
    CONSTRAINT fk_resource_section FOREIGN KEY (section_id) REFERENCES section (id) ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_resource_course ON resource (course_id);
CREATE INDEX idx_resource_section ON resource (section_id);

-- ----------------------------
-- Table `classroom`
-- ----------------------------
CREATE TABLE classroom (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    code        VARCHAR(16)  NOT NULL,
    description VARCHAR(255),
    teacher_id  BIGINT       NOT NULL,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_classroom_code (code),
    CONSTRAINT fk_classroom_teacher FOREIGN KEY (teacher_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_classroom_teacher ON classroom (teacher_id);

-- ----------------------------
-- Table `class_member`
-- ----------------------------
CREATE TABLE class_member (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    class_id  BIGINT NOT NULL,
    user_id   BIGINT NOT NULL,
    role      ENUM ('STUDENT', 'ASSISTANT', 'TEACHER') NOT NULL DEFAULT 'STUDENT',
    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_class_member (class_id, user_id),
    CONSTRAINT fk_class_member_class FOREIGN KEY (class_id) REFERENCES classroom (id) ON DELETE CASCADE,
    CONSTRAINT fk_class_member_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_class_member_user ON class_member (user_id);

-- ----------------------------
-- Table `assignment`
-- ----------------------------
CREATE TABLE assignment (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id   BIGINT       NOT NULL,
    class_id    BIGINT,
    title       VARCHAR(180) NOT NULL,
    description TEXT,
    deadline    TIMESTAMP,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_assignment_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE,
    CONSTRAINT fk_assignment_class FOREIGN KEY (class_id) REFERENCES classroom (id) ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_assignment_course ON assignment (course_id);
CREATE INDEX idx_assignment_class ON assignment (class_id);

-- ----------------------------
-- Table `submission`
-- ----------------------------
CREATE TABLE submission (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    user_id       BIGINT NOT NULL,
    content       TEXT,
    attachment    VARCHAR(255),
    score         INT,
    ai_comment    TEXT,
    created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    graded_at     TIMESTAMP NULL,
    UNIQUE KEY uk_submission (assignment_id, user_id),
    CONSTRAINT fk_submission_assignment FOREIGN KEY (assignment_id) REFERENCES assignment (id) ON DELETE CASCADE,
    CONSTRAINT fk_submission_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_submission_assignment ON submission (assignment_id);
CREATE INDEX idx_submission_user ON submission (user_id);

-- ----------------------------
-- Table `assignment_audit`
-- ----------------------------
CREATE TABLE assignment_audit (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    assignment_id  BIGINT      NOT NULL,
    submission_id  BIGINT,
    operator_id    BIGINT      NOT NULL,
    action         VARCHAR(40) NOT NULL,
    source         VARCHAR(40),
    before_score   DECIMAL(5, 2),
    after_score    DECIMAL(5, 2),
    before_state   JSON,
    after_state    JSON,
    message        VARCHAR(255),
    ai_used        TINYINT(1)  NOT NULL DEFAULT 0,
    created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_assignment_audit_assignment FOREIGN KEY (assignment_id) REFERENCES assignment (id) ON DELETE CASCADE,
    CONSTRAINT fk_assignment_audit_submission FOREIGN KEY (submission_id) REFERENCES submission (id) ON DELETE SET NULL,
    CONSTRAINT fk_assignment_audit_operator FOREIGN KEY (operator_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_assignment_audit_assignment ON assignment_audit (assignment_id, created_at);
CREATE INDEX idx_assignment_audit_operator ON assignment_audit (operator_id, created_at);

-- ----------------------------
-- Table `class_activity_log`
-- ----------------------------
CREATE TABLE class_activity_log (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    class_id      BIGINT,
    course_id     BIGINT,
    user_id       BIGINT,
    activity_type VARCHAR(40)  NOT NULL,
    title         VARCHAR(160),
    summary       VARCHAR(255),
    payload       JSON,
    importance    TINYINT      NOT NULL DEFAULT 0,
    occurred_at   TIMESTAMP    NOT NULL,
    created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_activity_class FOREIGN KEY (class_id) REFERENCES classroom (id) ON DELETE SET NULL,
    CONSTRAINT fk_activity_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE SET NULL,
    CONSTRAINT fk_activity_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_activity_class ON class_activity_log (class_id, occurred_at DESC);
CREATE INDEX idx_activity_course ON class_activity_log (course_id, occurred_at DESC);
CREATE INDEX idx_activity_user ON class_activity_log (user_id, occurred_at DESC);
CREATE INDEX idx_activity_type ON class_activity_log (activity_type, occurred_at DESC);

-- ----------------------------
-- Table `enroll`
-- ----------------------------
CREATE TABLE enroll (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT NOT NULL,
    course_id  BIGINT NOT NULL,
    status     ENUM ('ACTIVE', 'FINISHED', 'DROPPED') NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_enroll (user_id, course_id),
    CONSTRAINT fk_enroll_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE,
    CONSTRAINT fk_enroll_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_enroll_user ON enroll (user_id);

-- ----------------------------
-- Table `favorite`
-- ----------------------------
CREATE TABLE favorite (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT NOT NULL,
    course_id  BIGINT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_favorite (user_id, course_id),
    CONSTRAINT fk_favorite_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE,
    CONSTRAINT fk_favorite_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_favorite_user ON favorite (user_id);

-- ----------------------------
-- Table `progress`
-- ----------------------------
CREATE TABLE progress (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id       BIGINT NOT NULL,
    course_id     BIGINT NOT NULL,
    section_id    BIGINT NOT NULL,
    progress      TINYINT NOT NULL DEFAULT 0,
    last_learn_at TIMESTAMP NULL,
    updated_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_progress (user_id, section_id),
    CONSTRAINT fk_progress_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE,
    CONSTRAINT fk_progress_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE,
    CONSTRAINT fk_progress_section FOREIGN KEY (section_id) REFERENCES section (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_progress_user ON progress (user_id);

-- ----------------------------
-- Table `study_session`
-- ----------------------------
CREATE TABLE study_session (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id          BIGINT       NOT NULL,
    course_id        BIGINT,
    section_id       BIGINT,
    resource_id      BIGINT,
    source           VARCHAR(40),
    status           ENUM ('ACTIVE', 'COMPLETED', 'TIMEOUT', 'CANCELLED') NOT NULL DEFAULT 'ACTIVE',
    start_at         DATETIME     NOT NULL,
    end_at           DATETIME,
    duration_seconds INT          NOT NULL DEFAULT 0,
    created_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE,
    CONSTRAINT fk_session_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE SET NULL,
    CONSTRAINT fk_session_section FOREIGN KEY (section_id) REFERENCES section (id) ON DELETE SET NULL,
    CONSTRAINT fk_session_resource FOREIGN KEY (resource_id) REFERENCES resource (id) ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_session_user ON study_session (user_id, start_at);
CREATE INDEX idx_session_course ON study_session (course_id, start_at);

-- ----------------------------
-- Table `ai_rerank_metric`
-- ----------------------------
CREATE TABLE ai_rerank_metric (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    teacher_id BIGINT,
    scene VARCHAR(80),
    status VARCHAR(20),
    candidate_count INT,
    returned_count INT,
    adopted TINYINT(1) DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_ai_rerank_teacher_time ON ai_rerank_metric (teacher_id, created_at);
CREATE INDEX idx_ai_rerank_scene ON ai_rerank_metric (scene);

-- ----------------------------
-- Table `user_profile`
-- ----------------------------
CREATE TABLE user_profile (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id             BIGINT      NOT NULL UNIQUE,
    total_study_seconds BIGINT      NOT NULL DEFAULT 0,
    completed_courses   INT         NOT NULL DEFAULT 0,
    weekly_study_seconds BIGINT     NOT NULL DEFAULT 0,
    monthly_study_seconds BIGINT    NOT NULL DEFAULT 0,
    active_days_7d      INT         NOT NULL DEFAULT 0,
    active_days_30d     INT         NOT NULL DEFAULT 0,
    completion_rate     DECIMAL(5, 2)  NOT NULL DEFAULT 0,
    consistency_score   DECIMAL(5, 2)  NOT NULL DEFAULT 0,
    streak_days         INT         NOT NULL DEFAULT 0,
    last_active_at      TIMESTAMP   NULL,
    ai_session_count    INT         NOT NULL DEFAULT 0,
    preferred_difficulty VARCHAR(32),
    learning_motivation VARCHAR(64),
    learning_style      VARCHAR(64),
    recent_stats        JSON,
    interests           JSON,
    weak_topics         JSON,
    risk_flags          JSON,
    created_at          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_user_profile_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

-- ----------------------------
-- Table `teacher_profile`
-- ----------------------------
CREATE TABLE teacher_profile (
    id                      BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id                 BIGINT        NOT NULL UNIQUE,
    total_classes           INT           NOT NULL DEFAULT 0,
    total_learners          INT           NOT NULL DEFAULT 0,
    avg_grading_delay_hours DECIMAL(10, 2) NOT NULL DEFAULT 0,
    active_classrooms30d    INT           NOT NULL DEFAULT 0,
    ai_review_sessions      INT           NOT NULL DEFAULT 0,
    response_median_minutes DECIMAL(10, 2) NOT NULL DEFAULT 0,
    satisfaction_score      DECIMAL(5, 2) NOT NULL DEFAULT 0,
    last_active_at          TIMESTAMP     NULL,
    teaching_style          VARCHAR(64),
    focus_tags              JSON,
    assistant_usage         JSON,
    preferences             JSON,
    highlights              JSON,
    alerts                  JSON,
    created_at              TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_teacher_profile_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

-- ----------------------------
-- Table `notice`
-- ----------------------------
CREATE TABLE notice (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    title      VARCHAR(180) NOT NULL,
    content    TEXT         NOT NULL,
    created_by BIGINT       NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notice_creator FOREIGN KEY (created_by) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_notice_creator ON notice (created_by);

-- ----------------------------
-- Table `comment`
-- ----------------------------
CREATE TABLE comment (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id  BIGINT NOT NULL,
    user_id    BIGINT NOT NULL,
    content    TEXT   NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_comment_course FOREIGN KEY (course_id) REFERENCES course (id) ON DELETE CASCADE,
    CONSTRAINT fk_comment_user FOREIGN KEY (user_id) REFERENCES `user` (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_comment_course ON comment (course_id);
CREATE INDEX idx_comment_user ON comment (user_id);

-- ------------------------------------------------------------
--  Demo data load (merged from data.sql)
-- ------------------------------------------------------------

USE learning;

-- Make the script idempotent when re-run inside the same database
SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE comment;
TRUNCATE TABLE notice;
TRUNCATE TABLE progress;
TRUNCATE TABLE favorite;
TRUNCATE TABLE enroll;
TRUNCATE TABLE submission;
TRUNCATE TABLE assignment;
TRUNCATE TABLE class_member;
TRUNCATE TABLE classroom;
TRUNCATE TABLE resource;
TRUNCATE TABLE section;
TRUNCATE TABLE course;
TRUNCATE TABLE `user`;
SET FOREIGN_KEY_CHECKS = 1;

SET FOREIGN_KEY_CHECKS = 0;

-- Users ------------------------------------------------------
INSERT INTO `user` (id, email, phone, username, password_hash, role, nickname, avatar)
VALUES
    (1,   'admin@example.com',        NULL,        'admin',     '$2a$10$TcZQFb9omWMqP988mjFpVeREtMpnaVn2duV641pUFcZXfbWiS1q3G', 'ADMIN',   '平台管理员',  NULL),
    (10,  'li.teacher@example.com',   '13900001111','li-teacher', NULL,                                              'TEACHER', '李老师',    '/files/avatar/teacher-li.png'),
    (11,  'wang.teacher@example.com', '13900002222','wang-teacher',NULL,                                              'TEACHER', '王老师',    '/files/avatar/teacher-wang.png'),
    (20,  'sun.assistant@example.com','13900003333','sun-assistant',NULL,                                            'TEACHER', '孙助教',    NULL),
    (101, 'student.anna@example.com', '13800000001','anna',        NULL,                                              'STUDENT', 'Anna',     '/files/avatar/anna.png'),
    (102, 'student.bob@example.com',  '13800000002','bob',         NULL,                                              'STUDENT', 'Bob',      '/files/avatar/bob.png'),
    (103, 'student.cleo@example.com', '13800000003','cleo',        NULL,                                              'STUDENT', 'Cleo',     NULL),
    (104, 'student.david@example.com','13800000004','david',       NULL,                                              'STUDENT', 'David',    NULL);

-- Courses ----------------------------------------------------
INSERT INTO course (id, title, description, cover, tags, teacher_id, status, view_count, enroll_count)
VALUES
    (2001, 'Spring Boot 微服务实战', '端到端构建认证、作业与统计模块。', '/files/covers/spring-boot.jpg', 'Java,SpringBoot,后端', 10, 1, 520, 68),
    (2002, 'Vue 3 + Element Plus 教师后台', '实现课程、班级、公告的统一管理体验。', '/files/covers/vue3-dashboard.jpg', 'Vue3,ElementPlus,前端', 11, 1, 436, 52),
    (2003, '数据可视化图表工作坊', '以 ECharts 构建实时互动面板。', '/files/covers/echarts.jpg', '可视化,ECharts', 10, 1, 288, 31),
    (2004, '算法刷题营', '基础算法与刷题方法。', NULL, '算法,数据结构', 10, 1, 0, 0),
    (2005, '数据库设计实践', '范式与索引调优。',    NULL, 'MySQL,索引',     11, 1, 0, 0),
    (2006, '网络与WebSocket', '实时通信入门。',     NULL, '网络,WebSocket', 10, 1, 0, 0);

-- Sections ---------------------------------------------------
INSERT INTO section (id, course_id, title, sort)
VALUES
    (3001, 2001, '项目骨架与依赖管理', 1),
    (3002, 2001, '认证授权与 JWT 过滤器', 2),
    (3003, 2001, '作业/班级业务实现', 3),
    (3101, 2002, '设计系统与主题规范', 1),
    (3102, 2002, '课程/班级 CRUD 界面', 2),
    (3103, 2002, '公告与统计看板', 3),
    (3201, 2003, '数据清洗与指标选择', 1),
    (3202, 2003, '实时推送与图表刷新', 2);

-- Resources --------------------------------------------------
INSERT INTO resource (course_id, section_id, type, title, url, size)
VALUES
    (2001, 3001, 'video',    '项目初始化结构', '/files/resources/sb-init.mp4', 512000000),
    (2001, 3002, 'pdf',    'JWT 认证流程说明', '/files/resources/jwt-design.pdf', 2048000),
    (2001, 3003, 'video',    'MyBatis-Plus 增删改查演示', '/files/resources/mp-crud.mp4', 686000000),
    (2002, 3101, 'video',    'UI 设计体系搭建', '/files/resources/ui-system.mp4', 454000000),
    (2002, 3102, 'docx',   '课程页面交互稿', '/files/resources/course-ui.docx', 1880000),
    (2002, 3103, 'video',    'ECharts 统计看板联调', '/files/resources/dashboard.mp4', 398000000),
    (2003, 3201, 'video',    '指标选择与建模', '/files/resources/data-metrics.mp4', 321000000),
    (2003, 3202, 'pdf',    'WebSocket 增量推送实践', '/files/resources/ws-best-practice.pdf', 1024000),
    (2002, NULL,  'quiz',    'Teach 工作台测验题', '/files/resources/dashboard-quiz.json', 20480);

INSERT INTO class_member (class_id, user_id, role)
VALUES
    (4001, 10,  'TEACHER'),
    (4001, 20,  'ASSISTANT'),
    (4001, 101, 'STUDENT'),
    (4001, 102, 'STUDENT'),
    (4002, 11,  'TEACHER'),
    (4002, 101, 'STUDENT'),
    (4002, 103, 'STUDENT'),
    (4002, 104, 'STUDENT');

-- Assignments ------------------------------------------------
INSERT INTO assignment (id, course_id, class_id, title, description, deadline)
VALUES
    (5001, 2001, 4001, '完成认证模块集成', '实现登录、刷新 token、权限校验，并自测接口。', DATE_ADD(NOW(), INTERVAL 5 DAY)),
    (5002, 2001, 4001, '作业 CRUD API 完成度', '补齐作业/班级/资源删改接口与日志。', DATE_ADD(NOW(), INTERVAL 9 DAY)),
    (5003, 2002, 4002, '课程管理界面联调', '前端补齐课程 CRUD、状态提示与刷新逻辑。', DATE_ADD(NOW(), INTERVAL 7 DAY));

-- Submissions ------------------------------------------------
INSERT INTO submission (assignment_id, user_id, content, attachment, score, ai_comment, created_at, graded_at)
VALUES
    (5001, 101, '完成 JWT 过滤器、自定义异常处理，并提交 Postman 集合。', '/files/submissions/anna-auth.zip', 92, '流程顺畅，建议补充 refresh token 失效测试。', NOW(), NOW()),
    (5001, 102, '基础认证完成，待补充权限控制。', NULL, 75, '角色校验缺少单测，建议补齐。', NOW(), NOW()),
    (5003, 103, '课程管理页已联调，但缺少删除确认弹窗。', NULL, NULL, NULL, NOW(), NULL);

-- Enrollments & Favorites -----------------------------------
INSERT INTO enroll (user_id, course_id, status, created_at)
VALUES
    (101, 2001, 'ACTIVE', NOW()),
    (102, 2001, 'ACTIVE', NOW()),
    (101, 2002, 'ACTIVE', NOW()),
    (103, 2002, 'ACTIVE', NOW()),
    (104, 2003, 'ACTIVE', NOW());

INSERT INTO favorite (user_id, course_id, created_at)
VALUES
    (101, 2001, NOW()),
    (101, 2002, NOW()),
    (101, 2005, NOW()),
    (102, 2001, NOW()),
    (102, 2004, NOW()),
    (103, 2002, NOW()),
    (103, 2005, NOW()),
    (104, 2003, NOW()),
    (104, 2006, NOW());

-- Progress ---------------------------------------------------
INSERT INTO progress (user_id, course_id, section_id, progress, last_learn_at, updated_at)
VALUES
    (101, 2001, 3001, 100, NOW(), NOW()),
    (101, 2001, 3002, 80,  DATE_SUB(NOW(), INTERVAL 1 DAY), NOW()),
    (102, 2001, 3001, 75, DATE_SUB(NOW(), INTERVAL 3 DAY), NOW()),
    (103, 2002, 3101, 60, DATE_SUB(NOW(), INTERVAL 2 DAY), NOW()),
    (103, 2002, 3102, 40, DATE_SUB(NOW(), INTERVAL 4 DAY), NOW()),
    (104, 2003, 3201, 55, DATE_SUB(NOW(), INTERVAL 1 HOUR), NOW());

-- Notices & Comments ----------------------------------------
INSERT INTO notice (title, content, created_by, created_at)
VALUES
    ('系统例行维护', '本周日 01:00-03:00 进行数据库维护，请提前提交作业。', 1, NOW()),
    ('作业删除策略更新', '删除作业时将自动清理关联提交，请谨慎操作。', 10, NOW());

INSERT INTO comment (course_id, user_id, content, created_at)
VALUES
    (2001, 101, '课程讲解细致，实战案例贴近业务。', NOW()),
    (2001, 102, '希望增加更多对接前端的示例。', NOW()),
    (2002, 103, 'UI 设计指南很实用，期待更多主题示例。', NOW()),
    (2003, 104, '实时图表的部分希望能增加 WebSocket DEMO。', NOW());

-- 更新课程指标 ------------------------------------------------
UPDATE course
SET enroll_count = (SELECT COUNT(*) FROM enroll e WHERE e.course_id = course.id);

UPDATE course
SET view_count = view_count + FLOOR(RAND() * 40);

SET FOREIGN_KEY_CHECKS = 1;
