-- ============================================================================
-- Learning Platform Test Seed (schema-compatible)
-- 目的:
-- 1. 保留可直接登录的演示账号
-- 2. 为学生 / 教师 / 管理员主要页面提供可见测试数据
-- 3. 覆盖课程、班级、作业、播客、知识图谱、学习路径、通知、RAG 等模块
-- ============================================================================

BEGIN;

TRUNCATE TABLE
    notification,
    podcast,
    comment_like,
    comment,
    course_rating,
    user_achievement,
    achievement,
    wrong_question,
    video_progress,
    quiz_attempt,
    quiz_question,
    quiz,
    document_chunk_embedding,
    document_chunk,
    document,
    qa_chunk,
    knowledge_relation,
    knowledge_entity,
    knowledge_point,
    learning_path_progress,
    learning_path,
    study_session,
    progress,
    peer_review_result,
    peer_review_assignment,
    peer_review_task,
    submission,
    assignment_audit,
    assignment,
    favorite,
    enroll,
    class_activity_log,
    class_member,
    classroom,
    course_ai_profile,
    resource,
    section,
    course,
    admin_user_status,
    teacher_profile,
    user_profile,
    admin_settings,
    ai_rerank_metric,
    users
RESTART IDENTITY CASCADE;

-- ============================================================================
-- 1. 基础账号
-- ============================================================================
-- admin_demo   / Admin#12345
-- teacher_demo / Teacher#12345
-- student_demo / Student#12345

INSERT INTO users (id, email, phone, username, password_hash, role, nickname, avatar, created_at) VALUES
    (1, 'admin.demo@learning.com',   '13800000001', 'admin_demo',   '$2a$10$GgvUb1KWJ.3YtQ2y4DBv4.de.hPGpuFHBbMAICOcJwArl2jMXnK3i', 'ADMIN',   '平台管理员', 'https://api.dicebear.com/7.x/initials/svg?seed=AdminDemo',   NOW() - INTERVAL '240 days'),
    (2, 'teacher.demo@learning.com', '13800000002', 'teacher_demo', '$2a$10$OMjtpQX29mEg1DfwhUd1He0DXBLB1vpH4q1mcqYWxynx8.m3Jsh52', 'TEACHER', '陈老师',     'https://api.dicebear.com/7.x/initials/svg?seed=TeacherDemo', NOW() - INTERVAL '220 days'),
    (3, 'student.demo@learning.com', '13800000003', 'student_demo', '$2a$10$yLHBHu3pIVNYI1YyNrmPted7.2yCdv8MYEU.4gVza9xYbTV8vpUzK', 'STUDENT', '顾同学',     'https://api.dicebear.com/7.x/initials/svg?seed=StudentDemo', NOW() - INTERVAL '180 days'),
    (4, 'teacher.sun@learning.com',  '13800000004', 'teacher_sun',  '$2a$10$uxMdiRbq/kDYMFeWjncRbOEOIzfz/eiDBCqs8IJ77i07REMTQcVWe', 'TEACHER', '孙老师',     'https://api.dicebear.com/7.x/initials/svg?seed=TeacherSun',  NOW() - INTERVAL '210 days'),
    (5, 'teacher.zhou@learning.com', '13800000005', 'teacher_zhou', '$2a$10$uxMdiRbq/kDYMFeWjncRbOEOIzfz/eiDBCqs8IJ77i07REMTQcVWe', 'TEACHER', '周老师',     'https://api.dicebear.com/7.x/initials/svg?seed=TeacherZhou', NOW() - INTERVAL '205 days'),
    (6, 'student.lin@learning.com',  '13800000006', 'student_lin',  '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '林一',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentLin',  NOW() - INTERVAL '150 days'),
    (7, 'student.he@learning.com',   '13800000007', 'student_he',   '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '何晴',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentHe',   NOW() - INTERVAL '148 days'),
    (8, 'student.wu@learning.com',   '13800000008', 'student_wu',   '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '吴远',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentWu',   NOW() - INTERVAL '146 days'),
    (9, 'student.zhao@learning.com', '13800000009', 'student_zhao', '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '赵宁',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentZhao', NOW() - INTERVAL '145 days'),
    (10,'student.qian@learning.com', '13800000010', 'student_qian', '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '钱卓',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentQian', NOW() - INTERVAL '144 days'),
    (11,'student.xue@learning.com',  '13800000011', 'student_xue',  '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '薛岚',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentXue',  NOW() - INTERVAL '143 days'),
    (12,'student.tang@learning.com', '13800000012', 'student_tang', '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '唐禾',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentTang', NOW() - INTERVAL '142 days'),
    (13,'student.yan@learning.com',  '13800000013', 'student_yan',  '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '严可',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentYan',  NOW() - INTERVAL '141 days'),
    (14,'student.qin@learning.com',  '13800000014', 'student_qin',  '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '秦越',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentQin',  NOW() - INTERVAL '140 days'),
    (15,'student.luo@learning.com',  '13800000015', 'student_luo',  '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'STUDENT', '罗言',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentLuo',  NOW() - INTERVAL '139 days'),
    (16,'pending_demo@learning.com', '13800000016', 'pending_demo', '$2a$10$tiDUdBMsXKuBwvkRYu3cQuYJnwpUTgkEvlWdnzzMtHUeCQLWGEuTa', 'PENDING', '待分配用户', 'https://api.dicebear.com/7.x/initials/svg?seed=PendingDemo', NOW() - INTERVAL '5 days');

INSERT INTO admin_user_status (user_id, enabled, updated_at) VALUES
    (15, FALSE, NOW() - INTERVAL '2 days'),
    (16, TRUE, NOW() - INTERVAL '1 day');

INSERT INTO admin_settings (
    id, platform_name, description, contact_email, allow_registration, enable_ai, maintenance_mode, updated_at, updated_by
) VALUES (
    1,
    '个性化学习平台',
    '面向高校课程学习、作业批改、知识图谱和 AI 助教的演示环境。',
    'admin.demo@learning.com',
    TRUE,
    TRUE,
    FALSE,
    NOW() - INTERVAL '1 day',
    1
);

-- ============================================================================
-- 2. 用户画像 / 教师画像
-- ============================================================================

INSERT INTO teacher_profile (
    id, user_id, total_classes, total_learners, avg_grading_delay_hours, active_classrooms_30d,
    ai_review_sessions, response_median_minutes, satisfaction_score, last_active_at, teaching_style,
    focus_tags, assistant_usage, preferences, highlights, alerts, ai_grading_ratio,
    active_class_rank, created_at, updated_at
) VALUES
    (1, 2, 4, 68, 7.5, 4, 26, 18.0, 4.8, NOW() - INTERVAL '2 hours', 'interactive',
        '["人工智能","Spring Boot","课程设计"]',
        '{"assistant":18,"podcast":7,"rerank":4}',
        '{"tone":"鼓励式","detail":"适中"}',
        '["课程反馈稳定","播客使用率高"]',
        '["1名学生近期活跃下降"]',
        0.58,
        'TOP 10%',
        NOW() - INTERVAL '200 days',
        NOW() - INTERVAL '2 hours'
    ),
    (2, 4, 3, 44, 9.0, 3, 14, 26.0, 4.6, NOW() - INTERVAL '6 hours', 'systematic',
        '["数据库","算法","实验课"]',
        '{"assistant":9,"podcast":3,"rerank":2}',
        '{"tone":"严谨","detail":"深入"}',
        '["实验报告完成率高"]',
        '[]',
        0.36,
        'TOP 20%',
        NOW() - INTERVAL '190 days',
        NOW() - INTERVAL '6 hours'
    ),
    (3, 5, 4, 56, 6.5, 4, 22, 15.0, 4.9, NOW() - INTERVAL '4 hours', 'project-based',
        '["机器学习","深度学习","科研训练"]',
        '{"assistant":21,"podcast":6,"rerank":5}',
        '{"tone":"启发式","detail":"深入"}',
        '["实验课程满意度高","AI 画像配置完整"]',
        '["作业高峰期待批改较多"]',
        0.64,
        'TOP 8%',
        NOW() - INTERVAL '188 days',
        NOW() - INTERVAL '4 hours'
    );

INSERT INTO user_profile (
    id, user_id, total_study_seconds, completed_courses, weekly_study_seconds, monthly_study_seconds,
    active_days_7d, active_days_30d, completion_rate, consistency_score, streak_days, last_active_at,
    ai_session_count, ai_session_ratio, top_course_tags, preferred_difficulty, learning_motivation,
    learning_style, recent_stats, interests, weak_topics, risk_flags, created_at, updated_at
) VALUES
    (1, 2, 61200, 1, 14400, 50400, 5, 19, 68.0, 82.0, 6, NOW() - INTERVAL '2 hours', 24, 0.41, '["人工智能","课程设计"]', 'medium', '提升课堂互动效率', 'mixed', '{"trend":"up"}', '["AI助教","课程设计"]', '["无"]', '[]', NOW() - INTERVAL '200 days', NOW() - INTERVAL '2 hours'),
    (2, 3, 138600, 2, 19800, 75600, 6, 23, 74.0, 86.0, 9, NOW() - INTERVAL '90 minutes', 17, 0.38, '["人工智能","数据库","前端"]', 'medium', '准备课程项目和期末考试', 'visual', '{"weekHours":5.5}', '["AI","知识图谱","可视化"]', '["深度学习","数据库范式"]', '[]', NOW() - INTERVAL '180 days', NOW() - INTERVAL '90 minutes'),
    (3, 4, 50400, 0, 9600, 42000, 4, 17, 63.0, 79.0, 4, NOW() - INTERVAL '6 hours', 10, 0.24, '["数据库","算法"]', 'medium', '提升实验课反馈效率', 'reading', '{"weekHours":2.7}', '["数据库","实验设计"]', '["无"]', '[]', NOW() - INTERVAL '190 days', NOW() - INTERVAL '6 hours'),
    (4, 5, 67800, 1, 12600, 48600, 5, 21, 71.0, 84.0, 7, NOW() - INTERVAL '4 hours', 19, 0.47, '["机器学习","深度学习"]', 'hard', '优化科研训练课程', 'mixed', '{"weekHours":3.5}', '["科研训练","模型评估"]', '["无"]', '[]', NOW() - INTERVAL '188 days', NOW() - INTERVAL '4 hours'),
    (5, 6, 126000, 1, 17400, 64800, 6, 22, 69.0, 81.0, 8, NOW() - INTERVAL '3 hours', 12, 0.31, '["人工智能","Java"]', 'medium', '保持课程进度', 'visual', '{"weekHours":4.8}', '["AI","Java"]', '["算法复杂度"]', '[]', NOW() - INTERVAL '150 days', NOW() - INTERVAL '3 hours'),
    (6, 7, 112800, 1, 16200, 61200, 5, 20, 66.0, 78.0, 6, NOW() - INTERVAL '5 hours', 9, 0.24, '["人工智能","机器学习"]', 'medium', '准备竞赛项目', 'auditory', '{"weekHours":4.4}', '["机器学习","播客复习"]', '["卷积网络"]', '[]', NOW() - INTERVAL '148 days', NOW() - INTERVAL '5 hours'),
    (7, 8, 149400, 2, 22800, 79800, 7, 24, 83.0, 92.0, 14, NOW() - INTERVAL '45 minutes', 21, 0.52, '["人工智能","前端"]', 'hard', '冲刺高绩点', 'mixed', '{"weekHours":6.3}', '["AI","前端工程"]', '["无"]', '[]', NOW() - INTERVAL '146 days', NOW() - INTERVAL '45 minutes'),
    (8, 9, 83400, 0, 10800, 43200, 4, 16, 58.0, 66.0, 3, NOW() - INTERVAL '12 hours', 6, 0.17, '["数据库","写作"]', 'easy', '补齐基础课程', 'reading', '{"weekHours":3.1}', '["数据库","学术写作"]', '["数据库查询优化"]', '["needs_attention"]', NOW() - INTERVAL '145 days', NOW() - INTERVAL '12 hours'),
    (9, 10, 97200, 1, 13200, 56400, 5, 19, 61.0, 73.0, 5, NOW() - INTERVAL '9 hours', 8, 0.22, '["Java","数据库"]', 'medium', '平衡多门课程', 'mixed', '{"weekHours":3.8}', '["Java","数据库"]', '["事务隔离"]', '[]', NOW() - INTERVAL '144 days', NOW() - INTERVAL '9 hours'),
    (10, 11, 102600, 1, 14400, 58800, 5, 18, 64.0, 76.0, 6, NOW() - INTERVAL '7 hours', 11, 0.28, '["人工智能","机器学习"]', 'medium', '提升实验表现', 'visual', '{"weekHours":4.0}', '["机器学习","课程项目"]', '["特征工程"]', '[]', NOW() - INTERVAL '143 days', NOW() - INTERVAL '7 hours'),
    (11, 12, 117000, 1, 16800, 63000, 6, 21, 72.0, 85.0, 9, NOW() - INTERVAL '2 hours', 13, 0.34, '["AI","前端"]', 'medium', '准备演示答辩', 'visual', '{"weekHours":4.7}', '["AI播客","前端工程"]', '["训练技巧"]', '[]', NOW() - INTERVAL '142 days', NOW() - INTERVAL '2 hours'),
    (12, 13, 90600, 0, 12000, 48000, 4, 17, 55.0, 68.0, 4, NOW() - INTERVAL '1 day', 5, 0.15, '["数据库","算法"]', 'easy', '先补齐基础', 'reading', '{"weekHours":3.2}', '["数据库","算法"]', '["图算法"]', '["needs_attention"]', NOW() - INTERVAL '141 days', NOW() - INTERVAL '1 day'),
    (13, 14, 110400, 1, 15600, 60000, 5, 20, 67.0, 80.0, 7, NOW() - INTERVAL '8 hours', 12, 0.3, '["AI","数据库"]', 'medium', '准备课程展示', 'mixed', '{"weekHours":4.1}', '["知识图谱","数据库"]', '["大模型应用"]', '[]', NOW() - INTERVAL '140 days', NOW() - INTERVAL '8 hours'),
    (14, 15, 64800, 0, 7200, 29400, 3, 10, 42.0, 51.0, 1, NOW() - INTERVAL '3 days', 2, 0.08, '["学术写作"]', 'easy', '完成基础任务', 'reading', '{"weekHours":2.0}', '["写作"]', '["文献综述"]', '["disabled_account"]', NOW() - INTERVAL '139 days', NOW() - INTERVAL '3 days'),
    (15, 16, 0, 0, 0, 0, 0, 1, 0.0, 0.0, 0, NOW() - INTERVAL '1 day', 0, 0.0, '[]', 'easy', '待分配角色', 'mixed', '{"weekHours":0}', '[]', '[]', '["role_pending"]', NOW() - INTERVAL '5 days', NOW() - INTERVAL '1 day');

-- ============================================================================
-- 3. 课程 / 章节 / 资源 / 课程 AI 画像
-- ============================================================================

INSERT INTO course (id, title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at) VALUES
    (1, 'Java 企业级开发', '从 Spring Boot、认证授权到接口设计，完成一套完整教学项目。', 'https://picsum.photos/seed/course-java/800/450', 'java,springboot,backend,project', 2, 1, 1680, 42, NOW() - INTERVAL '120 days'),
    (2, '数据结构与算法', '梳理线性结构、树图结构与复杂度分析，配合题目训练。', 'https://picsum.photos/seed/course-dsa/800/450', 'algorithm,data-structure,coding', 4, 1, 1320, 34, NOW() - INTERVAL '118 days'),
    (3, '机器学习基础', '覆盖监督学习、特征工程、模型评估与实验设计。', 'https://picsum.photos/seed/course-ml/800/450', 'machine-learning,python,lab', 5, 1, 1540, 38, NOW() - INTERVAL '116 days'),
    (4, '深度学习实践', '从神经网络到卷积网络与训练策略，强调实验报告与复盘。', 'https://picsum.photos/seed/course-dl/800/450', 'deep-learning,cv,practice', 5, 1, 1280, 29, NOW() - INTERVAL '114 days'),
    (5, '人工智能导论', '围绕 AI 基础概念、机器学习与应用场景建立系统性认知。', 'https://picsum.photos/seed/course-ai/800/450', 'ai,intro,knowledge-graph,podcast', 2, 1, 2180, 46, NOW() - INTERVAL '112 days'),
    (6, '数据库系统原理', '讲解关系模型、事务、索引与查询优化，并配套实验数据。', 'https://picsum.photos/seed/course-db/800/450', 'database,sql,systems', 4, 1, 1420, 31, NOW() - INTERVAL '110 days'),
    (7, 'Vue 3 前端工程', '从组件拆分、状态管理到工程化配置，构建完整前端界面。', 'https://picsum.photos/seed/course-vue/800/450', 'vue,frontend,vite,ui', 2, 1, 1210, 26, NOW() - INTERVAL '108 days'),
    (8, '学术写作与检索', '面向论文写作与资料检索的训练课程，当前保留为草稿状态。', 'https://picsum.photos/seed/course-writing/800/450', 'writing,research,search', 5, 0, 360, 8, NOW() - INTERVAL '70 days');

INSERT INTO section (id, course_id, title, sort, created_at) VALUES
    (101, 1, '第1章 Spring Boot 项目骨架', 1, NOW() - INTERVAL '118 days'),
    (102, 1, '第2章 鉴权与会话管理', 2, NOW() - INTERVAL '117 days'),
    (103, 1, '第3章 文件上传与对象存储', 3, NOW() - INTERVAL '116 days'),
    (104, 1, '第4章 项目部署与巡检', 4, NOW() - INTERVAL '115 days'),
    (201, 2, '第1章 线性表与复杂度', 1, NOW() - INTERVAL '116 days'),
    (202, 2, '第2章 树与递归', 2, NOW() - INTERVAL '115 days'),
    (203, 2, '第3章 图算法导论', 3, NOW() - INTERVAL '114 days'),
    (204, 2, '第4章 排序与查找', 4, NOW() - INTERVAL '113 days'),
    (301, 3, '第1章 监督学习概览', 1, NOW() - INTERVAL '114 days'),
    (302, 3, '第2章 特征工程实践', 2, NOW() - INTERVAL '113 days'),
    (303, 3, '第3章 模型评估与调参', 3, NOW() - INTERVAL '112 days'),
    (304, 3, '第4章 实验报告撰写', 4, NOW() - INTERVAL '111 days'),
    (401, 4, '第1章 神经网络基础', 1, NOW() - INTERVAL '112 days'),
    (402, 4, '第2章 卷积网络与图像任务', 2, NOW() - INTERVAL '111 days'),
    (403, 4, '第3章 训练技巧与正则化', 3, NOW() - INTERVAL '110 days'),
    (404, 4, '第4章 模型复盘与实验总结', 4, NOW() - INTERVAL '109 days'),
    (501, 5, '第1章 人工智能概述', 1, NOW() - INTERVAL '110 days'),
    (502, 5, '第2章 机器学习基础', 2, NOW() - INTERVAL '109 days'),
    (503, 5, '第3章 深度学习入门', 3, NOW() - INTERVAL '108 days'),
    (504, 5, '第4章 AI 应用实践', 4, NOW() - INTERVAL '107 days'),
    (601, 6, '第1章 关系模型与 SQL', 1, NOW() - INTERVAL '108 days'),
    (602, 6, '第2章 事务与并发控制', 2, NOW() - INTERVAL '107 days'),
    (603, 6, '第3章 索引设计', 3, NOW() - INTERVAL '106 days'),
    (604, 6, '第4章 查询优化案例', 4, NOW() - INTERVAL '105 days'),
    (701, 7, '第1章 Vue 3 组件思维', 1, NOW() - INTERVAL '106 days'),
    (702, 7, '第2章 Pinia 状态管理', 2, NOW() - INTERVAL '105 days'),
    (703, 7, '第3章 Vite 工程化配置', 3, NOW() - INTERVAL '104 days'),
    (704, 7, '第4章 Element Plus 与页面整合', 4, NOW() - INTERVAL '103 days'),
    (801, 8, '第1章 论文结构与选题', 1, NOW() - INTERVAL '68 days'),
    (802, 8, '第2章 检索策略与文献整理', 2, NOW() - INTERVAL '67 days');

INSERT INTO resource (id, course_id, section_id, type, url, size, created_at) VALUES
    (1001, 1, 101, 'VIDEO', 'https://cdn.example.edu/java/springboot-project-intro.mp4', 258000000, NOW() - INTERVAL '118 days'),
    (1002, 1, 101, 'PDF',   'https://cdn.example.edu/java/springboot-project-outline.pdf', 5200000, NOW() - INTERVAL '118 days'),
    (1003, 1, 102, 'VIDEO', 'https://cdn.example.edu/java/auth-and-session.mp4', 286000000, NOW() - INTERVAL '117 days'),
    (1004, 1, 102, 'LINK',  'https://spring.io/projects/spring-security', 1024, NOW() - INTERVAL '117 days'),
    (1005, 1, 103, 'VIDEO', 'https://cdn.example.edu/java/file-storage-demo.mp4', 241000000, NOW() - INTERVAL '116 days'),
    (1006, 1, 103, 'PDF',   'https://cdn.example.edu/java/file-storage-checklist.pdf', 4300000, NOW() - INTERVAL '116 days'),
    (1007, 1, 104, 'VIDEO', 'https://cdn.example.edu/java/deploy-and-observe.mp4', 230000000, NOW() - INTERVAL '115 days'),
    (1008, 1, 104, 'LINK',  'https://docs.docker.com/get-started/', 1024, NOW() - INTERVAL '115 days'),
    (2001, 2, 201, 'VIDEO', 'https://cdn.example.edu/dsa/list-and-complexity.mp4', 198000000, NOW() - INTERVAL '116 days'),
    (2002, 2, 201, 'PDF',   'https://cdn.example.edu/dsa/list-and-complexity-notes.pdf', 3600000, NOW() - INTERVAL '116 days'),
    (2003, 2, 202, 'VIDEO', 'https://cdn.example.edu/dsa/tree-and-recursion.mp4', 214000000, NOW() - INTERVAL '115 days'),
    (2004, 2, 202, 'LINK',  'https://visualgo.net/en/bst', 1024, NOW() - INTERVAL '115 days'),
    (2005, 2, 203, 'VIDEO', 'https://cdn.example.edu/dsa/graph-basics.mp4', 225000000, NOW() - INTERVAL '114 days'),
    (2006, 2, 203, 'PDF',   'https://cdn.example.edu/dsa/graph-checklist.pdf', 3100000, NOW() - INTERVAL '114 days'),
    (2007, 2, 204, 'VIDEO', 'https://cdn.example.edu/dsa/sort-and-search.mp4', 203000000, NOW() - INTERVAL '113 days'),
    (2008, 2, 204, 'LINK',  'https://cp-algorithms.com/', 1024, NOW() - INTERVAL '113 days'),
    (3001, 3, 301, 'VIDEO', 'https://cdn.example.edu/ml/supervised-learning-overview.mp4', 216000000, NOW() - INTERVAL '114 days'),
    (3002, 3, 301, 'PDF',   'https://cdn.example.edu/ml/supervised-learning-notes.pdf', 4200000, NOW() - INTERVAL '114 days'),
    (3003, 3, 302, 'VIDEO', 'https://cdn.example.edu/ml/feature-engineering-lab.mp4', 228000000, NOW() - INTERVAL '113 days'),
    (3004, 3, 302, 'LINK',  'https://scikit-learn.org/stable/modules/preprocessing.html', 1024, NOW() - INTERVAL '113 days'),
    (3005, 3, 303, 'VIDEO', 'https://cdn.example.edu/ml/evaluation-and-tuning.mp4', 219000000, NOW() - INTERVAL '112 days'),
    (3006, 3, 303, 'PDF',   'https://cdn.example.edu/ml/evaluation-rubric.pdf', 3650000, NOW() - INTERVAL '112 days'),
    (3007, 3, 304, 'VIDEO', 'https://cdn.example.edu/ml/report-writing.mp4', 175000000, NOW() - INTERVAL '111 days'),
    (3008, 3, 304, 'LINK',  'https://www.overleaf.com/learn', 1024, NOW() - INTERVAL '111 days'),
    (4001, 4, 401, 'VIDEO', 'https://cdn.example.edu/dl/neural-network-basics.mp4', 238000000, NOW() - INTERVAL '112 days'),
    (4002, 4, 401, 'PDF',   'https://cdn.example.edu/dl/nn-cheatsheet.pdf', 3900000, NOW() - INTERVAL '112 days'),
    (4003, 4, 402, 'VIDEO', 'https://cdn.example.edu/dl/cnn-image-task.mp4', 264000000, NOW() - INTERVAL '111 days'),
    (4004, 4, 402, 'LINK',  'https://pytorch.org/tutorials/', 1024, NOW() - INTERVAL '111 days'),
    (4005, 4, 403, 'VIDEO', 'https://cdn.example.edu/dl/training-tricks.mp4', 207000000, NOW() - INTERVAL '110 days'),
    (4006, 4, 403, 'PDF',   'https://cdn.example.edu/dl/training-checklist.pdf', 2950000, NOW() - INTERVAL '110 days'),
    (4007, 4, 404, 'VIDEO', 'https://cdn.example.edu/dl/experiment-review.mp4', 186000000, NOW() - INTERVAL '109 days'),
    (4008, 4, 404, 'LINK',  'https://wandb.ai/site', 1024, NOW() - INTERVAL '109 days'),
    (5001, 5, 501, 'VIDEO', 'https://cdn.example.edu/ai/ch1-intro.mp4', 212000000, NOW() - INTERVAL '110 days'),
    (5002, 5, 501, 'PDF',   'https://cdn.example.edu/ai/ch1-intro-outline.pdf', 3880000, NOW() - INTERVAL '110 days'),
    (5003, 5, 502, 'VIDEO', 'https://cdn.example.edu/ai/ch2-machine-learning.mp4', 236000000, NOW() - INTERVAL '109 days'),
    (5004, 5, 502, 'LINK',  'https://developers.google.com/machine-learning/crash-course', 1024, NOW() - INTERVAL '109 days'),
    (5005, 5, 503, 'VIDEO', 'https://cdn.example.edu/ai/ch3-deep-learning.mp4', 244000000, NOW() - INTERVAL '108 days'),
    (5006, 5, 503, 'PDF',   'https://cdn.example.edu/ai/ch3-deep-learning-notes.pdf', 4020000, NOW() - INTERVAL '108 days'),
    (5007, 5, 504, 'VIDEO', 'https://cdn.example.edu/ai/ch4-ai-practice.mp4', 228000000, NOW() - INTERVAL '107 days'),
    (5008, 5, 504, 'AUDIO', 'https://cdn.example.edu/ai/ch4-ai-practice-review.mp3', 18000000, NOW() - INTERVAL '107 days'),
    (6001, 6, 601, 'VIDEO', 'https://cdn.example.edu/db/relational-model-and-sql.mp4', 220000000, NOW() - INTERVAL '108 days'),
    (6002, 6, 601, 'PDF',   'https://cdn.example.edu/db/sql-reference.pdf', 4100000, NOW() - INTERVAL '108 days'),
    (6003, 6, 602, 'VIDEO', 'https://cdn.example.edu/db/transaction-and-concurrency.mp4', 234000000, NOW() - INTERVAL '107 days'),
    (6004, 6, 602, 'LINK',  'https://www.postgresql.org/docs/current/transaction-iso.html', 1024, NOW() - INTERVAL '107 days'),
    (6005, 6, 603, 'VIDEO', 'https://cdn.example.edu/db/index-design.mp4', 226000000, NOW() - INTERVAL '106 days'),
    (6006, 6, 603, 'PDF',   'https://cdn.example.edu/db/index-patterns.pdf', 3480000, NOW() - INTERVAL '106 days'),
    (6007, 6, 604, 'VIDEO', 'https://cdn.example.edu/db/query-optimization-cases.mp4', 218000000, NOW() - INTERVAL '105 days'),
    (6008, 6, 604, 'LINK',  'https://use-the-index-luke.com/', 1024, NOW() - INTERVAL '105 days'),
    (7001, 7, 701, 'VIDEO', 'https://cdn.example.edu/vue/component-thinking.mp4', 174000000, NOW() - INTERVAL '106 days'),
    (7002, 7, 701, 'PDF',   'https://cdn.example.edu/vue/component-guide.pdf', 3100000, NOW() - INTERVAL '106 days'),
    (7003, 7, 702, 'VIDEO', 'https://cdn.example.edu/vue/pinia-state-management.mp4', 169000000, NOW() - INTERVAL '105 days'),
    (7004, 7, 702, 'LINK',  'https://pinia.vuejs.org/', 1024, NOW() - INTERVAL '105 days'),
    (7005, 7, 703, 'VIDEO', 'https://cdn.example.edu/vue/vite-engineering.mp4', 166000000, NOW() - INTERVAL '104 days'),
    (7006, 7, 703, 'PDF',   'https://cdn.example.edu/vue/vite-checklist.pdf', 2800000, NOW() - INTERVAL '104 days'),
    (7007, 7, 704, 'VIDEO', 'https://cdn.example.edu/vue/element-plus-integration.mp4', 182000000, NOW() - INTERVAL '103 days'),
    (7008, 7, 704, 'LINK',  'https://element-plus.org/', 1024, NOW() - INTERVAL '103 days'),
    (8001, 8, 801, 'PDF',   'https://cdn.example.edu/write/thesis-structure.pdf', 2800000, NOW() - INTERVAL '68 days'),
    (8002, 8, 802, 'LINK',  'https://scholar.google.com/', 1024, NOW() - INTERVAL '67 days');

INSERT INTO course_ai_profile (
    id, course_id, enabled, persona_name, persona_description, tone, expertise_level,
    friendliness_level, citation_preference, knowledge_outline, response_guidelines,
    sample_questions, created_at, updated_at
) VALUES
    (1, 5, TRUE, 'AI 导学助教', '会优先用生活化案例解释人工智能概念，再补充课程术语。', 'warm', 4, 5, 4,
        '["AI 基础概念","机器学习","深度学习","典型应用"]',
        '先给结论，再给课程中的对应章节；必要时提醒学生回看资源。',
        '["什么是监督学习？","卷积网络和全连接网络有什么区别？"]',
        NOW() - INTERVAL '40 days',
        NOW() - INTERVAL '2 days'
    ),
    (2, 3, TRUE, '机器学习实验教练', '更强调实验设计、指标选择和复盘逻辑。', 'precise', 5, 4, 5,
        '["监督学习","特征工程","模型评估","实验报告"]',
        '优先指出实验变量、评价指标和常见误区，尽量给出可复现实验建议。',
        '["如何判断过拟合？","实验报告应如何组织评价指标？"]',
        NOW() - INTERVAL '35 days',
        NOW() - INTERVAL '3 days'
    ),
    (3, 7, TRUE, '前端工程陪练', '擅长把页面拆成组件、状态和交互层次。', 'editorial', 4, 5, 3,
        '["组件设计","Pinia","Vite","Element Plus"]',
        '回答时优先强调页面结构、交互和样式统一性。',
        '["如何抽离结构型按钮？","如何统一弹窗外观？"]',
        NOW() - INTERVAL '30 days',
        NOW() - INTERVAL '1 day'
    );

-- ============================================================================
-- 4. 班级 / 选课 / 学习进度 / 学习会话
-- ============================================================================

INSERT INTO classroom (id, name, code, description, teacher_id, created_at) VALUES
    (1, 'AI 导论 2026 春季班', 'AI2601', '面向本科高年级学生的 AI 入门班，包含播客和知识图谱练习。', 2, NOW() - INTERVAL '90 days'),
    (2, 'Java 项目实战班', 'JV2601', '聚焦 Spring Boot 项目开发与接口联调。', 2, NOW() - INTERVAL '88 days'),
    (3, '机器学习实验班', 'ML2601', '围绕特征工程、实验报告和模型评估组织课堂活动。', 5, NOW() - INTERVAL '86 days'),
    (4, '数据库优化专题班', 'DB2601', '结合事务、索引和查询计划分析案例。', 4, NOW() - INTERVAL '84 days');

INSERT INTO class_member (id, class_id, user_id, role, joined_at) VALUES
    (1, 1, 3, 'STUDENT', NOW() - INTERVAL '82 days'),
    (2, 1, 6, 'STUDENT', NOW() - INTERVAL '82 days'),
    (3, 1, 7, 'STUDENT', NOW() - INTERVAL '81 days'),
    (4, 1, 8, 'STUDENT', NOW() - INTERVAL '81 days'),
    (5, 1, 11, 'ASSISTANT', NOW() - INTERVAL '80 days'),
    (6, 2, 3, 'STUDENT', NOW() - INTERVAL '79 days'),
    (7, 2, 9, 'STUDENT', NOW() - INTERVAL '79 days'),
    (8, 2, 10, 'STUDENT', NOW() - INTERVAL '78 days'),
    (9, 2, 12, 'STUDENT', NOW() - INTERVAL '78 days'),
    (10, 3, 3, 'STUDENT', NOW() - INTERVAL '77 days'),
    (11, 3, 7, 'STUDENT', NOW() - INTERVAL '77 days'),
    (12, 3, 8, 'STUDENT', NOW() - INTERVAL '76 days'),
    (13, 3, 11, 'STUDENT', NOW() - INTERVAL '76 days'),
    (14, 3, 13, 'STUDENT', NOW() - INTERVAL '75 days'),
    (15, 4, 3, 'STUDENT', NOW() - INTERVAL '75 days'),
    (16, 4, 9, 'STUDENT', NOW() - INTERVAL '74 days'),
    (17, 4, 10, 'STUDENT', NOW() - INTERVAL '74 days'),
    (18, 4, 14, 'STUDENT', NOW() - INTERVAL '73 days');

INSERT INTO enroll (id, user_id, course_id, created_at) VALUES
    (1, 3, 5, NOW() - INTERVAL '80 days'),
    (2, 3, 1, NOW() - INTERVAL '78 days'),
    (3, 3, 3, NOW() - INTERVAL '76 days'),
    (4, 3, 6, NOW() - INTERVAL '74 days'),
    (5, 6, 5, NOW() - INTERVAL '78 days'),
    (6, 6, 7, NOW() - INTERVAL '77 days'),
    (7, 7, 5, NOW() - INTERVAL '76 days'),
    (8, 7, 3, NOW() - INTERVAL '75 days'),
    (9, 8, 5, NOW() - INTERVAL '75 days'),
    (10, 8, 3, NOW() - INTERVAL '74 days'),
    (11, 9, 1, NOW() - INTERVAL '74 days'),
    (12, 9, 6, NOW() - INTERVAL '73 days'),
    (13, 10, 1, NOW() - INTERVAL '73 days'),
    (14, 10, 6, NOW() - INTERVAL '72 days'),
    (15, 11, 3, NOW() - INTERVAL '72 days'),
    (16, 11, 5, NOW() - INTERVAL '71 days'),
    (17, 12, 1, NOW() - INTERVAL '71 days'),
    (18, 12, 7, NOW() - INTERVAL '70 days'),
    (19, 13, 3, NOW() - INTERVAL '70 days'),
    (20, 13, 8, NOW() - INTERVAL '69 days'),
    (21, 14, 6, NOW() - INTERVAL '69 days'),
    (22, 15, 8, NOW() - INTERVAL '68 days');

INSERT INTO favorite (id, user_id, course_id, created_at) VALUES
    (1, 3, 5, NOW() - INTERVAL '25 days'),
    (2, 3, 6, NOW() - INTERVAL '24 days'),
    (3, 6, 7, NOW() - INTERVAL '23 days'),
    (4, 7, 3, NOW() - INTERVAL '22 days'),
    (5, 8, 5, NOW() - INTERVAL '21 days'),
    (6, 9, 1, NOW() - INTERVAL '20 days'),
    (7, 10, 6, NOW() - INTERVAL '19 days'),
    (8, 11, 5, NOW() - INTERVAL '18 days'),
    (9, 12, 7, NOW() - INTERVAL '17 days'),
    (10, 13, 3, NOW() - INTERVAL '16 days');

INSERT INTO progress (id, user_id, course_id, section_id, progress, last_learn_at) VALUES
    (1, 3, 5, 501, 100, NOW() - INTERVAL '1 day'),
    (2, 3, 5, 502, 68, NOW() - INTERVAL '8 hours'),
    (3, 3, 5, 503, 24, NOW() - INTERVAL '6 hours'),
    (4, 3, 1, 101, 85, NOW() - INTERVAL '2 days'),
    (5, 3, 1, 102, 52, NOW() - INTERVAL '18 hours'),
    (6, 3, 3, 301, 76, NOW() - INTERVAL '3 days'),
    (7, 3, 6, 601, 61, NOW() - INTERVAL '10 hours'),
    (8, 6, 5, 501, 72, NOW() - INTERVAL '1 day'),
    (9, 6, 7, 701, 58, NOW() - INTERVAL '12 hours'),
    (10, 7, 5, 502, 81, NOW() - INTERVAL '9 hours'),
    (11, 7, 3, 301, 65, NOW() - INTERVAL '2 days'),
    (12, 8, 5, 503, 47, NOW() - INTERVAL '5 hours'),
    (13, 8, 3, 302, 42, NOW() - INTERVAL '1 day'),
    (14, 9, 1, 101, 91, NOW() - INTERVAL '7 hours'),
    (15, 9, 6, 601, 54, NOW() - INTERVAL '16 hours'),
    (16, 10, 1, 102, 63, NOW() - INTERVAL '1 day'),
    (17, 10, 6, 602, 49, NOW() - INTERVAL '11 hours'),
    (18, 11, 3, 302, 74, NOW() - INTERVAL '13 hours'),
    (19, 11, 5, 504, 57, NOW() - INTERVAL '20 hours'),
    (20, 12, 1, 103, 44, NOW() - INTERVAL '2 days'),
    (21, 12, 7, 702, 69, NOW() - INTERVAL '14 hours'),
    (22, 13, 3, 303, 61, NOW() - INTERVAL '9 hours'),
    (23, 13, 8, 801, 38, NOW() - INTERVAL '4 days'),
    (24, 14, 6, 603, 52, NOW() - INTERVAL '1 day'),
    (25, 15, 8, 801, 18, NOW() - INTERVAL '5 days');

INSERT INTO video_progress (id, user_id, resource_id, course_id, play_position, duration, completed, updated_at) VALUES
    (1, 3, 5001, 5, 1180, 1180, TRUE, NOW() - INTERVAL '1 day'),
    (2, 3, 5003, 5, 980, 1440, FALSE, NOW() - INTERVAL '8 hours'),
    (3, 3, 1001, 1, 1240, 1460, FALSE, NOW() - INTERVAL '2 days'),
    (4, 8, 5005, 5, 860, 1320, FALSE, NOW() - INTERVAL '5 hours'),
    (5, 11, 5007, 5, 1280, 1280, TRUE, NOW() - INTERVAL '20 hours'),
    (6, 9, 6003, 6, 920, 1400, FALSE, NOW() - INTERVAL '16 hours');

INSERT INTO study_session (
    id, user_id, course_id, section_id, resource_id, source, status,
    start_at, end_at, duration_seconds, created_at, updated_at
)
SELECT
    100 + gs AS id,
    3 AS user_id,
    CASE gs % 4
        WHEN 0 THEN 5
        WHEN 1 THEN 1
        WHEN 2 THEN 3
        ELSE 6
    END AS course_id,
    CASE gs % 4
        WHEN 0 THEN 501 + (gs % 4)
        WHEN 1 THEN 101 + (gs % 4)
        WHEN 2 THEN 301 + (gs % 4)
        ELSE 601 + (gs % 4)
    END AS section_id,
    CASE gs % 4
        WHEN 0 THEN 5001 + (gs % 4) * 2
        WHEN 1 THEN 1001 + (gs % 4) * 2
        WHEN 2 THEN 3001 + (gs % 4) * 2
        ELSE 6001 + (gs % 4) * 2
    END AS resource_id,
    CASE gs % 3
        WHEN 0 THEN 'video'
        WHEN 1 THEN 'reading'
        ELSE 'podcast'
    END AS source,
    'COMPLETED' AS status,
    NOW() - ((gs + 1) || ' days')::INTERVAL - INTERVAL '75 minutes' AS start_at,
    NOW() - ((gs + 1) || ' days')::INTERVAL - INTERVAL '33 minutes' AS end_at,
    2520 AS duration_seconds,
    NOW() - ((gs + 1) || ' days')::INTERVAL - INTERVAL '75 minutes' AS created_at,
    NOW() - ((gs + 1) || ' days')::INTERVAL - INTERVAL '33 minutes' AS updated_at
FROM generate_series(0, 13) AS gs;

INSERT INTO study_session (
    id, user_id, course_id, section_id, resource_id, source, status,
    start_at, end_at, duration_seconds, created_at, updated_at
)
SELECT
    200 + ROW_NUMBER() OVER (ORDER BY user_id, day_offset) AS id,
    user_id,
    course_id,
    section_id,
    resource_id,
    source,
    'COMPLETED' AS status,
    NOW() - ((day_offset + 2) || ' days')::INTERVAL - INTERVAL '50 minutes' AS start_at,
    NOW() - ((day_offset + 2) || ' days')::INTERVAL - INTERVAL '20 minutes' AS end_at,
    1800 AS duration_seconds,
    NOW() - ((day_offset + 2) || ' days')::INTERVAL - INTERVAL '50 minutes' AS created_at,
    NOW() - ((day_offset + 2) || ' days')::INTERVAL - INTERVAL '20 minutes' AS updated_at
FROM (
    VALUES
        (6, 5, 501, 5001, 'video'),
        (7, 3, 301, 3001, 'reading'),
        (8, 5, 503, 5005, 'video'),
        (9, 1, 101, 1001, 'video'),
        (10, 6, 602, 6003, 'reading'),
        (11, 5, 504, 5007, 'podcast'),
        (12, 7, 702, 7003, 'video'),
        (13, 3, 303, 3005, 'reading'),
        (14, 6, 603, 6005, 'video')
) AS members(user_id, course_id, section_id, resource_id, source)
CROSS JOIN (
    VALUES (0), (2), (4), (6)
) AS offsets(day_offset);

-- ============================================================================
-- 5. 作业 / 提交 / 审核 / 测验 / 班级动态
-- ============================================================================

INSERT INTO assignment (id, course_id, class_id, title, description, deadline, created_at) VALUES
    (1, 5, 1, 'AI 概念速测', '围绕人工智能、机器学习和深度学习的核心概念完成简答题。', NOW() + INTERVAL '5 days', NOW() - INTERVAL '12 days'),
    (2, 5, 1, '学习路径反思日志', '结合学习路径节点，记录已掌握知识点与仍需加强的部分。', NOW() + INTERVAL '9 days', NOW() - INTERVAL '8 days'),
    (3, 1, 2, 'Spring Security 接口设计', '补全登录鉴权链路，并提交接口设计说明。', NOW() + INTERVAL '4 days', NOW() - INTERVAL '15 days'),
    (4, 3, 3, '特征工程实验记录', '完成特征选择、标准化和模型对比实验。', NOW() + INTERVAL '6 days', NOW() - INTERVAL '10 days'),
    (5, 6, 4, '事务隔离案例分析', '结合实验库分析四种事务隔离级别的表现差异。', NOW() + INTERVAL '3 days', NOW() - INTERVAL '13 days'),
    (6, 7, NULL, '组件拆分与弹窗规范', '从现有页面中挑选两个模块，完成弹窗与结构型按钮规范化重构。', NOW() + INTERVAL '11 days', NOW() - INTERVAL '7 days');

INSERT INTO submission (id, assignment_id, user_id, content, attachment, score, ai_comment, created_at, graded_at) VALUES
    (1, 1, 3, '我从感知、学习和决策三个维度总结了 AI 的核心能力，并补充了监督学习与非监督学习的差异。', 'https://cdn.example.edu/submissions/ai-concepts-student-demo.pdf', 94, '概念清晰，建议再补充一个具体应用场景。', NOW() - INTERVAL '6 days', NOW() - INTERVAL '5 days'),
    (2, 2, 3, '当前路径中我已经掌握了 AI 概念和部分机器学习基础，下一步准备补深度学习章节。', NULL, NULL, '结构完整，等待教师批阅。', NOW() - INTERVAL '2 days', NULL),
    (3, 3, 3, '接口设计采用 JWT + refresh token 方案，并补充了角色权限矩阵。', 'https://cdn.example.edu/submissions/security-api-design.docx', 91, '设计完整，建议补一个异常返回示例。', NOW() - INTERVAL '9 days', NOW() - INTERVAL '7 days'),
    (4, 4, 3, '对比了逻辑回归、随机森林与 XGBoost 在同一数据集上的表现。', 'https://cdn.example.edu/submissions/ml-feature-lab.xlsx', 89, '实验过程详细，后续可补误差分析。', NOW() - INTERVAL '4 days', NOW() - INTERVAL '2 days'),
    (5, 5, 3, '分别构造了脏读、不可重复读与幻读场景，并解释了 PostgreSQL 的表现。', NULL, 96, '案例完整，结论准确。', NOW() - INTERVAL '5 days', NOW() - INTERVAL '3 days'),
    (6, 1, 6, '整理了课堂上提到的 AI 分层结构，并举了推荐系统和图像识别的例子。', NULL, 84, '表达较完整，但概念边界还需加强。', NOW() - INTERVAL '5 days', NOW() - INTERVAL '4 days'),
    (7, 1, 7, '补充了机器学习与传统规则系统的区别，并尝试画出 AI 发展时间线。', NULL, 87, '整体不错，可再增强案例深度。', NOW() - INTERVAL '4 days', NOW() - INTERVAL '3 days'),
    (8, 4, 8, '实验中使用标准化与 PCA 降维，对模型泛化性能影响做了对比。', 'https://cdn.example.edu/submissions/feature-lab-student8.pdf', 90, '逻辑清楚，建议补充参数选择依据。', NOW() - INTERVAL '3 days', NOW() - INTERVAL '1 day'),
    (9, 5, 9, '从事务日志和锁等待两部分分析了隔离级别差异。', NULL, NULL, '已收到，等待批阅。', NOW() - INTERVAL '1 day', NULL),
    (10, 6, 12, '重新整理了页面中的弹窗结构与主次按钮层级。', 'https://cdn.example.edu/submissions/ui-guideline-demo.zip', 88, '结构清晰，建议继续统一空状态组件。', NOW() - INTERVAL '1 day', NOW() - INTERVAL '12 hours');

INSERT INTO peer_review_task (id, assignment_id, peer_count, rubric, max_score, status, created_by, created_at) VALUES
    (1, 1, 2, '从概念准确性、案例说明和表达结构三个维度给出评分与建议。', 100, 'OPEN', 2, NOW() - INTERVAL '4 days');

INSERT INTO peer_review_assignment (id, task_id, reviewer_id, submission_id) VALUES
    (1, 1, 3, 6),
    (2, 1, 6, 1);

INSERT INTO assignment_audit (
    id, assignment_id, submission_id, operator_id, action, source,
    before_score, after_score, before_state, after_state, message, ai_used, created_at
) VALUES
    (1, 1, 1, 2, 'GRADE', 'TEACHER', NULL, 94, 'submitted', 'graded', '教师已完成批改并附加课堂点评。', FALSE, NOW() - INTERVAL '5 days'),
    (2, 3, 3, 2, 'GRADE', 'AI_ASSIST', NULL, 91, 'submitted', 'graded', 'AI 给出初评，教师确认后保存。', TRUE, NOW() - INTERVAL '7 days'),
    (3, 4, 4, 5, 'RECHECK', 'TEACHER', 86, 89, 'graded', 'graded', '补充实验对比说明后上调成绩。', FALSE, NOW() - INTERVAL '2 days'),
    (4, 5, 5, 4, 'GRADE', 'TEACHER', NULL, 96, 'submitted', 'graded', '案例分析完整，直接评为优秀。', FALSE, NOW() - INTERVAL '3 days'),
    (5, 6, 10, 1, 'AUDIT', 'ADMIN', 88, 88, 'graded', 'approved', '管理员复核通过，无需调整。', FALSE, NOW() - INTERVAL '10 hours');

INSERT INTO quiz (
    id, course_id, class_id, section_id, title, description, duration_minutes,
    start_at, end_at, status, shuffle_questions, created_by, created_at
) VALUES (
    1, 1, 2, 102, 'Spring Security 随堂测验',
    '检查鉴权、会话与 Refresh Token 的核心边界。', 30,
    NOW() - INTERVAL '2 days', NOW() + INTERVAL '5 days',
    'PUBLISHED', FALSE, 2, NOW() - INTERVAL '2 days'
);

INSERT INTO quiz_question (id, quiz_id, type, content, options, answer, score, sort) VALUES
    (1, 1, 'SINGLE', 'Refresh Token 更适合存放在哪里？',
        '["localStorage","HttpOnly Cookie 或后端安全存储","URL 查询参数","页面全局变量"]'::jsonb,
        '"B"'::jsonb, 10, 1),
    (2, 1, 'MULTI', '一条完整的登录安全链路通常应包含哪些能力？',
        '["短期 Access Token","Refresh Token 轮换","服务端权限校验","把密码写入日志"]'::jsonb,
        '["A","B","C"]'::jsonb, 10, 2),
    (3, 1, 'SHORT', '请简述为什么前端路由守卫不能替代后端鉴权。',
        '[]'::jsonb,
        '"前端守卫只改善交互，真正的数据权限必须由后端在每个受保护入口校验。"'::jsonb,
        10, 3);

INSERT INTO quiz_attempt (
    id, quiz_id, user_id, answers, score, status, started_at, submitted_at
) VALUES (
    1, 1, 3,
    '{"1":"B","2":["A","B","C"],"3":"后端必须独立校验每个受保护接口。"}'::jsonb,
    93, 'SUBMITTED', NOW() - INTERVAL '1 day', NOW() - INTERVAL '23 hours'
);

INSERT INTO class_activity_log (
    id, class_id, course_id, user_id, activity_type, title, summary, payload,
    importance, occurred_at, created_at
) VALUES
    (1, 1, 5, 2, 'NOTICE_POSTED', '发布课程提醒', '教师发布了 AI 概念速测的截止提醒。', '{"assignmentId":1,"link":"/assignments"}', 4, NOW() - INTERVAL '3 days', NOW() - INTERVAL '3 days'),
    (2, 1, 5, 3, 'ASSIGNMENT_SUBMITTED', '提交 AI 概念速测', 'student_demo 已提交课程概念速测。', '{"submissionId":1,"assignmentId":1}', 5, NOW() - INTERVAL '6 days', NOW() - INTERVAL '6 days'),
    (3, 2, 1, 3, 'SECTION_COMPLETED', '完成鉴权章节', 'student_demo 完成了 Spring Security 章节学习。', '{"sectionId":102,"progress":85}', 3, NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),
    (4, 3, 3, 8, 'EXPERIMENT_REVIEWED', '实验报告已批阅', '特征工程实验报告已完成批阅并给出修改建议。', '{"submissionId":8,"score":90}', 4, NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day'),
    (5, 4, 6, 4, 'RESOURCE_UPDATED', '补充事务案例', '数据库专题班新增一份事务隔离对照材料。', '{"resourceId":6004}', 2, NOW() - INTERVAL '18 hours', NOW() - INTERVAL '18 hours'),
    (6, 1, 5, 3, 'PODCAST_READY', 'AI 播客已生成', '人工智能导论的课程播客已生成，可直接播放。', '{"podcastId":1,"link":"/podcasts"}', 5, NOW() - INTERVAL '7 hours', NOW() - INTERVAL '7 hours');

-- ============================================================================
-- 6. 互动内容 / 公告通知
-- ============================================================================

INSERT INTO comment (id, course_id, user_id, content, created_at) VALUES
    (1, 5, 3, '第 2 章的机器学习基础讲得很清楚，建议再补一个监督学习的小例子。', NOW() - INTERVAL '4 days'),
    (2, 5, 6, 'AI 播客适合通勤听，复习体验比纯文字轻松很多。', NOW() - INTERVAL '3 days'),
    (3, 5, 2, '已收到反馈，下周会补充一个分类任务案例。', NOW() - INTERVAL '3 days'),
    (4, 1, 3, 'Spring Security 章节的接口示例很有帮助，尤其是刷新 token 的部分。', NOW() - INTERVAL '5 days'),
    (5, 3, 8, '实验报告模板很实用，希望再给一个评分示例。', NOW() - INTERVAL '2 days'),
    (6, 6, 9, '事务隔离部分建议结合数据库锁图来理解。', NOW() - INTERVAL '2 days'),
    (7, 7, 12, '弹窗规范和按钮层级讲解对前端重构很有帮助。', NOW() - INTERVAL '1 day'),
    (8, 5, 11, '课程详情里的知识图谱入口已经很好用了，期待后续补充更多实体关系。', NOW() - INTERVAL '20 hours'),
    (9, 3, 3, '特征工程章节如果能配一个真实数据集会更容易上手。', NOW() - INTERVAL '14 hours');

INSERT INTO comment_like (id, comment_id, user_id, created_at) VALUES
    (1, 1, 6, NOW() - INTERVAL '3 days'),
    (2, 1, 7, NOW() - INTERVAL '3 days'),
    (3, 2, 3, NOW() - INTERVAL '2 days'),
    (4, 4, 10, NOW() - INTERVAL '4 days'),
    (5, 7, 3, NOW() - INTERVAL '12 hours'),
    (6, 8, 2, NOW() - INTERVAL '10 hours');

INSERT INTO course_rating (id, course_id, user_id, score, created_at, updated_at) VALUES
    (1, 5, 3, 5, NOW() - INTERVAL '6 days', NOW() - INTERVAL '6 days'),
    (2, 5, 6, 4, NOW() - INTERVAL '5 days', NOW() - INTERVAL '5 days'),
    (3, 1, 3, 5, NOW() - INTERVAL '8 days', NOW() - INTERVAL '8 days'),
    (4, 3, 8, 4, NOW() - INTERVAL '4 days', NOW() - INTERVAL '4 days'),
    (5, 6, 9, 5, NOW() - INTERVAL '3 days', NOW() - INTERVAL '3 days'),
    (6, 7, 12, 4, NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),
    (7, 5, 11, 5, NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day');

INSERT INTO notice (id, title, content, created_at, created_by, priority) VALUES
    (1, '本周作业与播客更新', 'AI 导论课程已发布本周作业提醒，同时新增一条可播放的课程播客。', NOW() - INTERVAL '3 days', 1, 'HIGH'),
    (2, '数据库实验环境说明', '请同学们在实验前确认 PostgreSQL 与 Redis 服务均已启动。', NOW() - INTERVAL '2 days', 1, 'NORMAL'),
    (3, '教师端资源整理提醒', '本周将统一收口弹窗与结构型按钮的视觉规范，请各课程教师同步检查。', NOW() - INTERVAL '1 day', 1, 'NORMAL'),
    (4, '系统联调窗口通知', '本周晚间会进行一次 AI、Embedding 与 TTS 连通性巡检。', NOW() - INTERVAL '12 hours', 1, 'HIGH');

INSERT INTO notification (id, user_id, type, title, content, link, is_read, created_at, read_at) VALUES
    (1, 3, 'assignment', '作业已批改', 'AI 概念速测已完成批改，点击查看得分和点评。', '/assignments', TRUE, NOW() - INTERVAL '5 days', NOW() - INTERVAL '4 days'),
    (2, 3, 'podcast', '播客已生成', '人工智能导论的课程播客已生成，可以直接播放。', '/podcasts', FALSE, NOW() - INTERVAL '7 hours', NULL),
    (3, 3, 'learning-path', '学习路径已更新', '系统根据你的最近进度重新整理了学习路径节点。', '/learning-path?courseId=5', FALSE, NOW() - INTERVAL '20 hours', NULL),
    (4, 2, 'submission', '收到新的作业提交', 'AI 导论 2026 春季班新增 2 份待批改作业。', '/teach/assignments', FALSE, NOW() - INTERVAL '8 hours', NULL),
    (5, 2, 'classroom', '班级活跃度上升', 'AI 导论春季班今日新增 3 条学习动态。', '/teach/classes', TRUE, NOW() - INTERVAL '1 day', NOW() - INTERVAL '18 hours'),
    (6, 1, 'audit', '审核复核完成', '一条作业审核记录已完成复核。', '/admin/audit', TRUE, NOW() - INTERVAL '10 hours', NOW() - INTERVAL '9 hours'),
    (7, 1, 'system', '系统设置已保存', 'Embedding 与 TTS 相关配置已更新。', '/admin/settings', TRUE, NOW() - INTERVAL '9 hours', NOW() - INTERVAL '8 hours'),
    (8, 11, 'course', '章节学习建议', 'AI 应用实践章节仍有两个知识点待完成。', '/course/5', FALSE, NOW() - INTERVAL '6 hours', NULL),
    (9, 12, 'resource', '前端课程新增资源', 'Vue 3 前端工程新增一份弹窗规范参考资料。', '/course/7', FALSE, NOW() - INTERVAL '3 hours', NULL),
    (10, 9, 'notice', '课程公告更新', '数据库实验环境说明已发布。', '/notices', FALSE, NOW() - INTERVAL '2 hours', NULL);

-- ============================================================================
-- 7. 知识图谱 / 学习路径 / 播客
-- ============================================================================

INSERT INTO knowledge_point (
    id, section_id, course_id, name, description, difficulty, prerequisites,
    estimated_minutes, tags, sort, created_at
) VALUES
    (1, 501, 5, 'AI 定义与发展阶段', '理解人工智能的定义、阶段演进与典型里程碑。', 1, ARRAY[]::bigint[], 18, 'ai,intro,history', 1, NOW() - INTERVAL '60 days'),
    (2, 501, 5, '智能体与环境', '掌握智能体、感知、决策与执行之间的关系。', 2, ARRAY[1]::bigint[], 22, 'agent,environment', 2, NOW() - INTERVAL '60 days'),
    (3, 502, 5, '监督学习', '理解输入、标签、训练与泛化的基本流程。', 2, ARRAY[1,2]::bigint[], 26, 'ml,supervised', 3, NOW() - INTERVAL '59 days'),
    (4, 502, 5, '非监督学习', '理解聚类、降维等无标签任务的典型目标。', 3, ARRAY[1,2]::bigint[], 24, 'ml,unsupervised', 4, NOW() - INTERVAL '59 days'),
    (5, 503, 5, '神经网络基础', '理解神经网络、激活函数与训练流程。', 3, ARRAY[3]::bigint[], 28, 'dl,network', 5, NOW() - INTERVAL '58 days'),
    (6, 503, 5, '卷积网络入门', '理解卷积、池化与图像任务中的基本应用。', 4, ARRAY[5]::bigint[], 30, 'cnn,vision', 6, NOW() - INTERVAL '58 days'),
    (7, 504, 5, 'AI 场景化应用', '认识推荐系统、语音助手、知识图谱等应用场景。', 2, ARRAY[3,4]::bigint[], 20, 'application,recommendation', 7, NOW() - INTERVAL '57 days'),
    (8, 504, 5, 'AI 风险与伦理', '理解隐私、偏见与可解释性问题。', 3, ARRAY[7]::bigint[], 18, 'ethics,risk', 8, NOW() - INTERVAL '57 days'),
    (9, 301, 3, '数据集划分', '训练集、验证集和测试集的角色与使用方式。', 2, ARRAY[]::bigint[], 18, 'dataset,evaluation', 1, NOW() - INTERVAL '56 days'),
    (10, 302, 3, '特征标准化', '理解标准化与归一化在实验中的差异。', 2, ARRAY[9]::bigint[], 24, 'feature,scaling', 2, NOW() - INTERVAL '56 days'),
    (11, 601, 6, '关系模型', '掌握实体、关系和范式的基础概念。', 2, ARRAY[]::bigint[], 20, 'database,relation', 1, NOW() - INTERVAL '55 days'),
    (12, 602, 6, '事务隔离', '理解并发事务中的隔离级别和常见问题。', 3, ARRAY[11]::bigint[], 26, 'transaction,isolation', 2, NOW() - INTERVAL '55 days');

INSERT INTO knowledge_entity (
    id, course_id, name, type, description, importance, embedding, created_at, updated_at, section_id, resource_id
) VALUES
    (1, 5, '人工智能', 'CONCEPT', '课程的核心总概念，关联所有章节。', 5, '[0.01,0.02,0.03]', NOW() - INTERVAL '50 days', NOW() - INTERVAL '6 hours', 501, 5001),
    (2, 5, '机器学习', 'CONCEPT', '连接基础 AI 概念与深度学习模块。', 5, '[0.02,0.03,0.04]', NOW() - INTERVAL '50 days', NOW() - INTERVAL '6 hours', 502, 5003),
    (3, 5, '深度学习', 'CONCEPT', '课程后半段的核心知识实体。', 4, '[0.03,0.04,0.05]', NOW() - INTERVAL '49 days', NOW() - INTERVAL '5 hours', 503, 5005),
    (4, 5, '知识图谱', 'APPLICATION', 'AI 应用实践中的重要场景之一。', 4, '[0.04,0.05,0.06]', NOW() - INTERVAL '49 days', NOW() - INTERVAL '5 hours', 504, 5007),
    (5, 5, '推荐系统', 'APPLICATION', '用于串联学习路径、资源推荐等业务场景。', 4, '[0.05,0.06,0.07]', NOW() - INTERVAL '48 days', NOW() - INTERVAL '4 hours', 504, 5008),
    (6, 3, '特征工程', 'SKILL', '机器学习实验中的关键方法。', 5, '[0.06,0.07,0.08]', NOW() - INTERVAL '48 days', NOW() - INTERVAL '4 hours', 302, 3003),
    (7, 3, '模型评估', 'SKILL', '用于解释实验结果与参数调整。', 4, '[0.07,0.08,0.09]', NOW() - INTERVAL '47 days', NOW() - INTERVAL '3 hours', 303, 3005),
    (8, 6, '事务隔离', 'CONCEPT', '数据库课程中的关键实体。', 5, '[0.08,0.09,0.10]', NOW() - INTERVAL '47 days', NOW() - INTERVAL '3 hours', 602, 6003),
    (9, 7, '结构型按钮', 'UI_PATTERN', '前端课程中的界面结构语言要素。', 4, '[0.09,0.10,0.11]', NOW() - INTERVAL '46 days', NOW() - INTERVAL '2 hours', 704, 7007),
    (10, 7, '弹窗规范', 'UI_PATTERN', '前端课程里统一交互层级的重要实践。', 4, '[0.10,0.11,0.12]', NOW() - INTERVAL '46 days', NOW() - INTERVAL '2 hours', 704, 7007);

INSERT INTO knowledge_relation (id, source_id, target_id, relation_type, strength, created_at) VALUES
    (1, 1, 2, 'FOUNDATION_OF', 0.92, NOW() - INTERVAL '45 days'),
    (2, 2, 3, 'EXTENDS_TO', 0.89, NOW() - INTERVAL '45 days'),
    (3, 3, 4, 'APPLIED_IN', 0.84, NOW() - INTERVAL '44 days'),
    (4, 2, 5, 'APPLIED_IN', 0.81, NOW() - INTERVAL '44 days'),
    (5, 6, 7, 'SUPPORTS', 0.86, NOW() - INTERVAL '43 days'),
    (6, 8, 5, 'RELATES_TO', 0.72, NOW() - INTERVAL '43 days'),
    (7, 9, 10, 'COMPLEMENTS', 0.91, NOW() - INTERVAL '42 days');

INSERT INTO learning_path (
    id, user_id, course_id, path_type, path_data, total_points, completed_points,
    ai_reason, ai_confidence, status, started_at, completed_at, created_at, updated_at
) VALUES
    (
        1, 3, 5, 'PERSONALIZED',
        '[
          {"id":1,"knowledgePointId":1,"sectionId":501,"title":"AI 定义与发展阶段","status":"COMPLETED","recommendedMinutes":18},
          {"id":2,"knowledgePointId":2,"sectionId":501,"title":"智能体与环境","status":"COMPLETED","recommendedMinutes":22},
          {"id":3,"knowledgePointId":3,"sectionId":502,"title":"监督学习","status":"IN_PROGRESS","recommendedMinutes":26},
          {"id":4,"knowledgePointId":4,"sectionId":502,"title":"非监督学习","status":"PENDING","recommendedMinutes":24},
          {"id":5,"knowledgePointId":5,"sectionId":503,"title":"神经网络基础","status":"PENDING","recommendedMinutes":28},
          {"id":6,"knowledgePointId":7,"sectionId":504,"title":"AI 场景化应用","status":"PENDING","recommendedMinutes":20}
        ]'::jsonb,
        6, 2,
        '根据 student_demo 最近在 AI 导论课程中的学习轨迹，优先补足监督学习与应用实践环节。',
        0.93,
        'ACTIVE',
        NOW() - INTERVAL '12 days',
        NULL,
        NOW() - INTERVAL '12 days',
        NOW() - INTERVAL '5 hours'
    ),
    (
        2, 11, 5, 'REVIEW',
        '[
          {"id":1,"knowledgePointId":3,"sectionId":502,"title":"监督学习","status":"COMPLETED","recommendedMinutes":20},
          {"id":2,"knowledgePointId":5,"sectionId":503,"title":"神经网络基础","status":"IN_PROGRESS","recommendedMinutes":24},
          {"id":3,"knowledgePointId":7,"sectionId":504,"title":"AI 场景化应用","status":"PENDING","recommendedMinutes":18}
        ]'::jsonb,
        3, 1,
        '系统识别到你已具备基础概念，建议进入复习与应用串联阶段。',
        0.88,
        'ACTIVE',
        NOW() - INTERVAL '9 days',
        NULL,
        NOW() - INTERVAL '9 days',
        NOW() - INTERVAL '8 hours'
    ),
    (
        3, 9, 6, 'FOUNDATION',
        '[
          {"id":1,"knowledgePointId":11,"sectionId":601,"title":"关系模型","status":"COMPLETED","recommendedMinutes":20},
          {"id":2,"knowledgePointId":12,"sectionId":602,"title":"事务隔离","status":"IN_PROGRESS","recommendedMinutes":26}
        ]'::jsonb,
        2, 1,
        '数据库课程建议先夯实关系模型，再进入事务隔离案例。',
        0.85,
        'ACTIVE',
        NOW() - INTERVAL '7 days',
        NULL,
        NOW() - INTERVAL '7 days',
        NOW() - INTERVAL '9 hours'
    );

INSERT INTO learning_path_progress (
    id, path_id, knowledge_point_id, section_id, status, score, time_spent_seconds, completed_at, created_at
) VALUES
    (1, 1, 1, 501, 'COMPLETED', 98, 1280, NOW() - INTERVAL '10 days', NOW() - INTERVAL '12 days'),
    (2, 1, 2, 501, 'COMPLETED', 92, 1520, NOW() - INTERVAL '9 days', NOW() - INTERVAL '12 days'),
    (3, 1, 3, 502, 'IN_PROGRESS', 76, 1180, NULL, NOW() - INTERVAL '11 days'),
    (4, 1, 4, 502, 'PENDING', 0, 0, NULL, NOW() - INTERVAL '11 days'),
    (5, 1, 5, 503, 'PENDING', 0, 0, NULL, NOW() - INTERVAL '11 days'),
    (6, 1, 7, 504, 'PENDING', 0, 0, NULL, NOW() - INTERVAL '11 days'),
    (7, 2, 3, 502, 'COMPLETED', 88, 1040, NOW() - INTERVAL '6 days', NOW() - INTERVAL '9 days'),
    (8, 2, 5, 503, 'IN_PROGRESS', 71, 980, NULL, NOW() - INTERVAL '9 days'),
    (9, 2, 7, 504, 'PENDING', 0, 0, NULL, NOW() - INTERVAL '9 days'),
    (10, 3, 11, 601, 'COMPLETED', 90, 1120, NOW() - INTERVAL '5 days', NOW() - INTERVAL '7 days'),
    (11, 3, 12, 602, 'IN_PROGRESS', 67, 860, NULL, NOW() - INTERVAL '7 days');

INSERT INTO podcast (
    id, user_id, course_id, section_id, title, script, audio_url, status,
    duration_seconds, created_at, updated_at
) VALUES
    (1, 3, 5, 504, 'AI 应用实践导读', '本期播客围绕推荐系统、知识图谱和语音助手三个案例，帮助你快速回顾课程重点。', 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3', 'completed', 684, NOW() - INTERVAL '7 hours', NOW() - INTERVAL '6 hours'),
    (2, 3, 5, 503, '深度学习入门脚本', '这里是已生成的脚本草稿，后续可以继续转成语音版本。', NULL, 'script_only', 0, NOW() - INTERVAL '1 day', NOW() - INTERVAL '22 hours'),
    (3, 3, 1, 102, '鉴权章节回顾', '系统正在根据章节内容生成播客音频，请稍后查看。', NULL, 'processing', 0, NOW() - INTERVAL '2 hours', NOW() - INTERVAL '90 minutes'),
    (4, 2, 5, 501, 'AI 课程开场导读', '教师端生成的一条课程导读播客，用于示范课堂使用方式。', 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3', 'completed', 512, NOW() - INTERVAL '3 days', NOW() - INTERVAL '3 days');

-- ============================================================================
-- 8. 成就 / 错题 / RAG 文档 / AI 评估
-- ============================================================================

INSERT INTO achievement (id, code, name, description, icon, category, threshold, rarity, points) VALUES
    (1, 'FIRST_FINISH', '首个章节完成', '完成任意课程的首个章节学习。', 'Flag', 'learning', 1, 'common', 10),
    (2, 'PODCAST_LISTENER', '播客学习者', '收听至少 3 次 AI 播客内容。', 'Headphones', 'engagement', 3, 'rare', 20),
    (3, 'ASSIGNMENT_STREAK', '连续提交', '连续按时提交 3 次作业。', 'FileCheck', 'assignment', 3, 'rare', 25),
    (4, 'GRAPH_EXPLORER', '知识图谱探索者', '查看并使用知识图谱完成学习导航。', 'Network', 'exploration', 1, 'epic', 30);

INSERT INTO user_achievement (id, user_id, achievement_id, progress, unlocked, unlocked_at) VALUES
    (1, 3, 1, 1, TRUE, NOW() - INTERVAL '20 days'),
    (2, 3, 2, 3, TRUE, NOW() - INTERVAL '2 days'),
    (3, 3, 3, 2, FALSE, NULL),
    (4, 3, 4, 1, TRUE, NOW() - INTERVAL '1 day'),
    (5, 11, 1, 1, TRUE, NOW() - INTERVAL '15 days'),
    (6, 12, 3, 3, TRUE, NOW() - INTERVAL '3 days'),
    (7, 9, 1, 1, TRUE, NOW() - INTERVAL '7 days');

INSERT INTO wrong_question (
    id, user_id, course_id, assignment_id, question_content, correct_answer, user_answer,
    explanation, mastered, review_count, created_at, last_reviewed_at
) VALUES
    (1, 3, 5, 1, '请解释监督学习与非监督学习的差异。', '监督学习依赖带标签数据，非监督学习处理无标签数据并寻找结构。', '监督学习就是更高级的 AI，非监督学习是规则系统。', '已在错因分析中补充标签依赖与目标差异。', FALSE, 2, NOW() - INTERVAL '6 days', NOW() - INTERVAL '2 days'),
    (2, 3, 1, 3, 'Refresh Token 适合存放在哪里？', '通常存放在 HttpOnly Cookie 或后端安全存储中。', '直接放在 localStorage 里即可。', '需要强调 HttpOnly Cookie 与刷新流程的安全边界。', FALSE, 1, NOW() - INTERVAL '8 days', NOW() - INTERVAL '3 days'),
    (3, 9, 6, 5, '事务隔离中的幻读指什么？', '同一事务内两次范围查询得到的记录集合不一致。', '事务提交顺序不一致导致死锁。', '幻读与死锁并非同一概念，建议结合范围查询案例理解。', FALSE, 1, NOW() - INTERVAL '2 days', NOW() - INTERVAL '18 hours');

INSERT INTO document (
    id, user_id, course_id, class_id, file_name, file_type, file_url, file_path,
    status, chunk_count, upload_time, visibility
) VALUES
    (1, 2, 5, 1, 'AI 导论课程讲义.pdf', 'application/pdf', 'https://cdn.example.edu/docs/ai-course-guide.pdf', '/docs/ai-course-guide.pdf', 'READY', 2, NOW() - INTERVAL '14 days', 'course'),
    (2, 3, 5, 1, '个人复习笔记.md', 'text/markdown', 'https://cdn.example.edu/docs/student-demo-notes.md', '/docs/student-demo-notes.md', 'READY', 2, NOW() - INTERVAL '5 days', 'private'),
    (3, 5, 3, 3, '特征工程实验讲义.pdf', 'application/pdf', 'https://cdn.example.edu/docs/feature-lab-handbook.pdf', '/docs/feature-lab-handbook.pdf', 'READY', 2, NOW() - INTERVAL '10 days', 'course');

INSERT INTO document_chunk (id, document_id, chunk_index, page_no, content) VALUES
    (1, 1, 0, 1, '人工智能导论课程讲义：第一部分介绍 AI 的定义、发展阶段与常见应用。'),
    (2, 1, 1, 2, '第二部分聚焦机器学习与深度学习的差异，并引入知识图谱案例。'),
    (3, 2, 0, 1, 'student_demo 的个人复习笔记：监督学习依赖标签，深度学习适合处理复杂表征。'),
    (4, 2, 1, 2, '播客适合在通勤时复习课程重点，尤其适合概念回顾。'),
    (5, 3, 0, 1, '特征工程实验讲义：标准化、缺失值处理与特征筛选是实验基础。'),
    (6, 3, 1, 2, '模型评估需要结合交叉验证、精确率、召回率和 F1 指标。');

INSERT INTO document_chunk_embedding (id, chunk_id, embedding, subject, grade, tags) VALUES
    (1, 1, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '人工智能', '大学', 'AI,课程讲义'),
    (2, 2, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '人工智能', '大学', '机器学习,知识图谱'),
    (3, 3, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '人工智能', '大学', '复习笔记,监督学习'),
    (4, 4, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '人工智能', '大学', '播客,复习'),
    (5, 5, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '机器学习', '大学', '特征工程,实验'),
    (6, 6, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '机器学习', '大学', '模型评估,实验');

INSERT INTO qa_chunk (
    id, source, owner_id, course_id, class_id, visibility, content,
    embedding, meta, created_at, updated_at
) VALUES
    (1, 'document', 2, 5, 1, 'course', 'AI 的定义强调让机器表现出类似人类智能的能力。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":1,"chunkId":1,"topic":"AI 定义"}'::jsonb, NOW() - INTERVAL '14 days', NOW() - INTERVAL '14 days'),
    (2, 'document', 2, 5, 1, 'course', '机器学习与深度学习在表示学习能力上存在明显差异。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":1,"chunkId":2,"topic":"机器学习"}'::jsonb, NOW() - INTERVAL '14 days', NOW() - INTERVAL '14 days'),
    (3, 'note', 3, 5, 1, 'private', '监督学习依赖标签，非监督学习负责发现潜在结构。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":2,"chunkId":3,"topic":"监督学习"}'::jsonb, NOW() - INTERVAL '5 days', NOW() - INTERVAL '5 days'),
    (4, 'note', 3, 5, 1, 'private', '播客适合用来做章节复盘，但仍需要回看图表与公式。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":2,"chunkId":4,"topic":"播客学习"}'::jsonb, NOW() - INTERVAL '5 days', NOW() - INTERVAL '5 days'),
    (5, 'document', 5, 3, 3, 'course', '特征工程实验中需要先统一量纲，再对模型进行对比。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":3,"chunkId":5,"topic":"特征工程"}'::jsonb, NOW() - INTERVAL '10 days', NOW() - INTERVAL '10 days'),
    (6, 'document', 5, 3, 3, 'course', '模型评估时应结合交叉验证与多种指标共同判断。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":3,"chunkId":6,"topic":"模型评估"}'::jsonb, NOW() - INTERVAL '10 days', NOW() - INTERVAL '10 days');

INSERT INTO ai_rerank_metric (
    id, teacher_id, scene, status, candidate_count, returned_count, adopted, created_at
) VALUES
    (1, 2, 'teacher-home', 'SUCCESS', 12, 5, TRUE, NOW() - INTERVAL '1 day'),
    (2, 5, 'course-recommend', 'SUCCESS', 9, 4, TRUE, NOW() - INTERVAL '20 hours'),
    (3, 2, 'assistant-sidebar', 'FALLBACK', 6, 3, FALSE, NOW() - INTERVAL '6 hours');

SELECT setval(pg_get_serial_sequence('users', 'id'), COALESCE((SELECT MAX(id) FROM users), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('course', 'id'), COALESCE((SELECT MAX(id) FROM course), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('section', 'id'), COALESCE((SELECT MAX(id) FROM section), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('resource', 'id'), COALESCE((SELECT MAX(id) FROM resource), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('course_ai_profile', 'id'), COALESCE((SELECT MAX(id) FROM course_ai_profile), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('classroom', 'id'), COALESCE((SELECT MAX(id) FROM classroom), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('class_member', 'id'), COALESCE((SELECT MAX(id) FROM class_member), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('class_activity_log', 'id'), COALESCE((SELECT MAX(id) FROM class_activity_log), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('enroll', 'id'), COALESCE((SELECT MAX(id) FROM enroll), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('favorite', 'id'), COALESCE((SELECT MAX(id) FROM favorite), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('progress', 'id'), COALESCE((SELECT MAX(id) FROM progress), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('study_session', 'id'), COALESCE((SELECT MAX(id) FROM study_session), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('assignment', 'id'), COALESCE((SELECT MAX(id) FROM assignment), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('submission', 'id'), COALESCE((SELECT MAX(id) FROM submission), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('peer_review_task', 'id'), COALESCE((SELECT MAX(id) FROM peer_review_task), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('peer_review_assignment', 'id'), COALESCE((SELECT MAX(id) FROM peer_review_assignment), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('peer_review_result', 'id'), COALESCE((SELECT MAX(id) FROM peer_review_result), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('assignment_audit', 'id'), COALESCE((SELECT MAX(id) FROM assignment_audit), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('quiz', 'id'), COALESCE((SELECT MAX(id) FROM quiz), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('quiz_question', 'id'), COALESCE((SELECT MAX(id) FROM quiz_question), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('quiz_attempt', 'id'), COALESCE((SELECT MAX(id) FROM quiz_attempt), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('notice', 'id'), COALESCE((SELECT MAX(id) FROM notice), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('comment', 'id'), COALESCE((SELECT MAX(id) FROM comment), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('comment_like', 'id'), COALESCE((SELECT MAX(id) FROM comment_like), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('course_rating', 'id'), COALESCE((SELECT MAX(id) FROM course_rating), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('podcast', 'id'), COALESCE((SELECT MAX(id) FROM podcast), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('achievement', 'id'), COALESCE((SELECT MAX(id) FROM achievement), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('user_achievement', 'id'), COALESCE((SELECT MAX(id) FROM user_achievement), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('wrong_question', 'id'), COALESCE((SELECT MAX(id) FROM wrong_question), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('video_progress', 'id'), COALESCE((SELECT MAX(id) FROM video_progress), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('document', 'id'), COALESCE((SELECT MAX(id) FROM document), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('document_chunk', 'id'), COALESCE((SELECT MAX(id) FROM document_chunk), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('document_chunk_embedding', 'id'), COALESCE((SELECT MAX(id) FROM document_chunk_embedding), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('qa_chunk', 'id'), COALESCE((SELECT MAX(id) FROM qa_chunk), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('knowledge_entity', 'id'), COALESCE((SELECT MAX(id) FROM knowledge_entity), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('knowledge_relation', 'id'), COALESCE((SELECT MAX(id) FROM knowledge_relation), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('knowledge_point', 'id'), COALESCE((SELECT MAX(id) FROM knowledge_point), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('learning_path', 'id'), COALESCE((SELECT MAX(id) FROM learning_path), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('learning_path_progress', 'id'), COALESCE((SELECT MAX(id) FROM learning_path_progress), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('admin_settings', 'id'), COALESCE((SELECT MAX(id) FROM admin_settings), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('teacher_profile', 'id'), COALESCE((SELECT MAX(id) FROM teacher_profile), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('user_profile', 'id'), COALESCE((SELECT MAX(id) FROM user_profile), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('ai_rerank_metric', 'id'), COALESCE((SELECT MAX(id) FROM ai_rerank_metric), 0) + 1, false);
SELECT setval(pg_get_serial_sequence('notification', 'id'), COALESCE((SELECT MAX(id) FROM notification), 0) + 1, false);

COMMIT;

SELECT 'users' AS table_name, COUNT(*) AS total FROM users
UNION ALL
SELECT 'course', COUNT(*) FROM course
UNION ALL
SELECT 'section', COUNT(*) FROM section
UNION ALL
SELECT 'resource', COUNT(*) FROM resource
UNION ALL
SELECT 'classroom', COUNT(*) FROM classroom
UNION ALL
SELECT 'class_member', COUNT(*) FROM class_member
UNION ALL
SELECT 'enroll', COUNT(*) FROM enroll
UNION ALL
SELECT 'progress', COUNT(*) FROM progress
UNION ALL
SELECT 'study_session', COUNT(*) FROM study_session
UNION ALL
SELECT 'assignment', COUNT(*) FROM assignment
UNION ALL
SELECT 'submission', COUNT(*) FROM submission
UNION ALL
SELECT 'quiz', COUNT(*) FROM quiz
UNION ALL
SELECT 'comment', COUNT(*) FROM comment
UNION ALL
SELECT 'podcast', COUNT(*) FROM podcast
UNION ALL
SELECT 'knowledge_entity', COUNT(*) FROM knowledge_entity
UNION ALL
SELECT 'learning_path', COUNT(*) FROM learning_path
UNION ALL
SELECT 'document', COUNT(*) FROM document
UNION ALL
SELECT 'qa_chunk', COUNT(*) FROM qa_chunk
ORDER BY table_name;
