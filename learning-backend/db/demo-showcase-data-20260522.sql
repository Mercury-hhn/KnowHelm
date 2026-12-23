-- Demo showcase data for project presentation.
--
-- Purpose:
--   Adds one compact, realistic demonstration course with class members,
--   learning progress, resources, assignments, quiz, analytics signals,
--   knowledge graph, messages, notices, podcast and RAG document records.
--
-- Suggested import:
--   psql "$DATABASE_URL" -f learning-backend/db/demo-showcase-data-20260522.sql
--   PowerShell + Docker:
--   Get-Content .\learning-backend\db\demo-showcase-data-20260522.sql | docker exec -i learning-postgres psql -U postgres -d learning
--
-- Primary demo accounts:
--   admin_demo   / 123456
--   teacher_demo / 123456
--   student_demo / 123456
-- Supporting comparison students also use password 123456.

BEGIN;

-- Compatibility for older local demo databases whose tables existed before
-- later migrations added these columns.
ALTER TABLE podcast ADD COLUMN IF NOT EXISTS review_comment TEXT;
ALTER TABLE podcast ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP;

-- Keep this file repeatable. Delete only fixed high-id demo rows.
DELETE FROM direct_message WHERE id BETWEEN 92000 AND 92099;
DELETE FROM ai_rerank_metric WHERE id BETWEEN 92100 AND 92199;
DELETE FROM innovation_metric_event WHERE id BETWEEN 91900 AND 91999;
DELETE FROM knowledge_mastery_event WHERE id BETWEEN 91800 AND 91899;
DELETE FROM knowledge_mastery WHERE id BETWEEN 91700 AND 91799;
DELETE FROM quiz_attempt WHERE id BETWEEN 91600 AND 91699;
DELETE FROM quiz_question WHERE id BETWEEN 91500 AND 91599;
DELETE FROM quiz WHERE id BETWEEN 91400 AND 91499;
DELETE FROM document_chunk_embedding WHERE id BETWEEN 91300 AND 91399;
DELETE FROM document_chunk WHERE id BETWEEN 91200 AND 91299;
DELETE FROM document WHERE id BETWEEN 91100 AND 91199;
DELETE FROM qa_chunk WHERE id BETWEEN 92200 AND 92299;
DELETE FROM wrong_question WHERE id BETWEEN 91000 AND 91099;
DELETE FROM user_achievement WHERE id BETWEEN 90900 AND 90999;
DELETE FROM achievement WHERE id BETWEEN 90800 AND 90899;
DELETE FROM podcast WHERE id BETWEEN 90700 AND 90799;
DELETE FROM notification WHERE id BETWEEN 90600 AND 90699;
DELETE FROM notice WHERE id BETWEEN 90600 AND 90699;
DELETE FROM course_rating WHERE id BETWEEN 90500 AND 90599;
DELETE FROM comment_like WHERE id BETWEEN 90400 AND 90499;
DELETE FROM comment WHERE id BETWEEN 90300 AND 90399;
DELETE FROM class_activity_log WHERE id BETWEEN 90200 AND 90299;
DELETE FROM assignment_audit WHERE id BETWEEN 90100 AND 90199;
DELETE FROM submission WHERE id BETWEEN 90000 AND 90099;
DELETE FROM assignment WHERE id BETWEEN 89900 AND 89999;
DELETE FROM video_progress WHERE id BETWEEN 89800 AND 89899;
DELETE FROM study_session WHERE id BETWEEN 89700 AND 89799;
DELETE FROM progress WHERE id BETWEEN 89600 AND 89699;
DELETE FROM learning_path_progress WHERE id BETWEEN 89500 AND 89599;
DELETE FROM learning_path WHERE id BETWEEN 89400 AND 89499;
DELETE FROM knowledge_relation WHERE id BETWEEN 89300 AND 89399;
DELETE FROM knowledge_entity WHERE id BETWEEN 89200 AND 89299;
DELETE FROM knowledge_point WHERE id BETWEEN 89100 AND 89199;
DELETE FROM enroll WHERE id BETWEEN 89000 AND 89099;
DELETE FROM favorite WHERE id BETWEEN 88900 AND 88999;
DELETE FROM class_member WHERE id BETWEEN 88800 AND 88899;
DELETE FROM classroom WHERE id BETWEEN 88700 AND 88799;
DELETE FROM course_ai_profile WHERE id BETWEEN 88600 AND 88699;
DELETE FROM resource WHERE id BETWEEN 88500 AND 88599;
DELETE FROM section WHERE id BETWEEN 88400 AND 88499;
DELETE FROM course WHERE id BETWEEN 88300 AND 88399;
DELETE FROM user_profile WHERE id IN (3, 7, 8, 9, 10, 12, 13) OR user_id IN (1, 2, 3, 7, 8, 9, 10, 12, 13);
DELETE FROM teacher_profile WHERE id = 2 OR user_id = 2;
DELETE FROM admin_user_status WHERE user_id IN (1, 2, 3, 7, 8, 9, 10, 12, 13);

-- Unify local demo passwords to 123456.
UPDATE users
SET password_hash = '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.';

-- Upsert the primary demo accounts and supporting comparison students.
INSERT INTO users (id, email, phone, username, password_hash, role, nickname, avatar, created_at) VALUES
  (1, 'admin.demo@learning.com',   '13800000001', 'admin_demo',   '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'ADMIN',   '平台管理员', 'https://api.dicebear.com/7.x/initials/svg?seed=AdminDemo',   NOW() - INTERVAL '240 days'),
  (2, 'teacher.demo@learning.com', '13800000002', 'teacher_demo', '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'TEACHER', '陈老师',     'https://api.dicebear.com/7.x/initials/svg?seed=TeacherDemo', NOW() - INTERVAL '220 days'),
  (3, 'student.demo@learning.com', '13800000003', 'student_demo', '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'STUDENT', '顾同学',     'https://api.dicebear.com/7.x/initials/svg?seed=StudentDemo', NOW() - INTERVAL '180 days'),
  (7, 'student.he@learning.com',   '13800000007', 'student_he',   '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'STUDENT', '何晴',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentHe',   NOW() - INTERVAL '148 days'),
  (8, 'student.wu@learning.com',   '13800000008', 'student_wu',   '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'STUDENT', '吴远',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentWu',   NOW() - INTERVAL '146 days'),
  (9, 'student.zhao@learning.com', '13800000009', 'student_zhao', '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'STUDENT', '赵宁',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentZhao', NOW() - INTERVAL '145 days'),
  (13,'student.yan@learning.com',  '13800000013', 'student_yan',  '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'STUDENT', '严可',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentYan',  NOW() - INTERVAL '141 days'),
  (10,'student.qian@learning.com', '13800000010', 'student_qian', '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'STUDENT', '钱卓',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentQian', NOW() - INTERVAL '144 days'),
  (12,'student.tang@learning.com', '13800000012', 'student_tang', '$2a$10$gp/ydEoetNjrJ1mxZSl6Ze0ezOPpL5cfvXdFPsq2ngCE3rW1HdRj.', 'STUDENT', '唐禾',       'https://api.dicebear.com/7.x/initials/svg?seed=StudentTang', NOW() - INTERVAL '142 days')
ON CONFLICT (id) DO UPDATE SET
  email = EXCLUDED.email,
  phone = EXCLUDED.phone,
  username = EXCLUDED.username,
  password_hash = EXCLUDED.password_hash,
  role = EXCLUDED.role,
  nickname = EXCLUDED.nickname,
  avatar = EXCLUDED.avatar;

INSERT INTO admin_user_status (user_id, enabled, updated_at) VALUES
  (1, TRUE, NOW()),
  (2, TRUE, NOW()),
  (3, TRUE, NOW()),
  (7, TRUE, NOW()),
  (8, TRUE, NOW()),
  (9, TRUE, NOW()),
  (13, TRUE, NOW()),
  (10, TRUE, NOW()),
  (12, TRUE, NOW()),
  (16, FALSE, NOW() - INTERVAL '1 day')
ON CONFLICT (user_id) DO UPDATE SET
  enabled = EXCLUDED.enabled,
  updated_at = EXCLUDED.updated_at;

INSERT INTO admin_settings (
  id, platform_name, description, contact_email,
  allow_registration, enable_ai, maintenance_mode, updated_at, updated_by
) VALUES (
  1,
  '知航学苑演示环境',
  '面向答辩演示的 AI 个性化学习平台，已启用课程资源、学习画像、RAG 检索、教师干预与后台治理样例数据。',
  'admin.demo@learning.com',
  TRUE,
  TRUE,
  FALSE,
  NOW() - INTERVAL '30 minutes',
  1
)
ON CONFLICT (id) DO UPDATE SET
  platform_name = EXCLUDED.platform_name,
  description = EXCLUDED.description,
  contact_email = EXCLUDED.contact_email,
  allow_registration = EXCLUDED.allow_registration,
  enable_ai = EXCLUDED.enable_ai,
  maintenance_mode = EXCLUDED.maintenance_mode,
  updated_at = EXCLUDED.updated_at,
  updated_by = EXCLUDED.updated_by;

INSERT INTO teacher_profile (
  id, user_id, total_classes, total_learners, avg_grading_delay_hours,
  active_classrooms_30d, ai_review_sessions, response_median_minutes,
  satisfaction_score, last_active_at, teaching_style, focus_tags,
  assistant_usage, preferences, highlights, alerts, ai_grading_ratio,
  active_class_rank, created_at, updated_at
) VALUES (
  2, 2, 1, 4, 3.2,
  1, 18, 11.5,
  4.8, NOW() - INTERVAL '20 minutes', '数据驱动型教学',
  '["RAG","学习画像","知识图谱","教师干预"]',
  '{"assistantSessions":18,"quizGeneration":6,"podcastPublished":2}',
  '{"defaultCourse":88301,"dashboardPeriod":"7d"}',
  '["班级活跃度稳定","证据链问答使用率高","作业批改及时"]',
  '["林沐需要复盘召回率概念"]',
  0.64, 'top-10%', NOW() - INTERVAL '100 days', NOW()
);

INSERT INTO user_profile (
  id, user_id, total_study_seconds, completed_courses, weekly_study_seconds,
  monthly_study_seconds, active_days_7d, active_days_30d, completion_rate,
  consistency_score, streak_days, last_active_at, ai_session_count,
  ai_session_ratio, top_course_tags, preferred_difficulty, learning_motivation,
  learning_style, recent_stats, interests, weak_topics, risk_flags,
  created_at, updated_at
) VALUES
  (3, 3, 148200, 2, 19200, 70400, 6, 24, 78.0, 86.0, 8, NOW() - INTERVAL '35 minutes', 22, 0.42, '["RAG","机器学习","知识图谱"]', 'medium', '准备课程演示答辩', 'visual', '{"weekHours":5.3,"quizAvg":84}', '["AI教学","证据链"]', '["召回率","混淆矩阵"]', '[]', NOW() - INTERVAL '100 days', NOW()),
  (7, 7, 176400, 3, 22800, 83200, 7, 27, 91.0, 92.0, 12, NOW() - INTERVAL '18 minutes', 15, 0.31, '["学习画像","RAG"]', 'hard', '冲刺优秀展示', 'mixed', '{"weekHours":6.2,"quizAvg":92}', '["学习分析","知识图谱"]', '[]', '[]', NOW() - INTERVAL '98 days', NOW()),
  (8, 8, 108000, 1, 12600, 51200, 4, 19, 63.0, 71.0, 3, NOW() - INTERVAL '9 hours', 7, 0.18, '["机器学习","后端"]', 'medium', '补齐核心概念', 'reading', '{"weekHours":3.5,"quizAvg":67}', '["模型评估"]', '["过拟合","指标选择"]', '["needs_attention"]', NOW() - INTERVAL '96 days', NOW()),
  (9, 9, 121800, 1, 15600, 57400, 5, 21, 72.0, 78.0, 5, NOW() - INTERVAL '3 hours', 11, 0.26, '["RAG","前端"]', 'medium', '完成阶段项目', 'visual', '{"weekHours":4.3,"quizAvg":79}', '["可视化","AI助教"]', '["向量检索"]', '[]', NOW() - INTERVAL '94 days', NOW()),
  (13, 13, 95400, 1, 10800, 46600, 4, 17, 58.0, 64.0, 2, NOW() - INTERVAL '1 day', 5, 0.14, '["提示工程","RAG"]', 'easy', '跟上课程节奏', 'reading', '{"weekHours":3.0,"quizAvg":61}', '["提示词"]', '["证据链","知识实体"]', '["low_activity"]', NOW() - INTERVAL '90 days', NOW()),
  (10, 10, 132600, 2, 17400, 62500, 6, 23, 83.0, 84.0, 6, NOW() - INTERVAL '55 minutes', 14, 0.33, '["知识图谱","可视化"]', 'medium', '准备小组汇报', 'mixed', '{"weekHours":4.8,"quizAvg":88}', '["图谱构建"]', '["干预策略"]', '[]', NOW() - INTERVAL '88 days', NOW()),
  (12, 12, 73200, 0, 7200, 31800, 3, 13, 46.0, 53.0, 1, NOW() - INTERVAL '2 days', 3, 0.08, '["机器学习","RAG"]', 'easy', '完成基础达标', 'visual', '{"weekHours":2.0,"quizAvg":52}', '["视频学习"]', '["向量检索","重排策略"]', '["high_risk","inactive_2d"]', NOW() - INTERVAL '86 days', NOW());

-- Course, sections and resources.
INSERT INTO course (id, title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at) VALUES
  (88301, 'AI 教学平台演示课：RAG 与学习画像', '面向毕业设计演示的完整课程样例，覆盖资源学习、作业批改、在线测验、知识图谱、RAG 证据链和教师干预。', 'https://picsum.photos/seed/showcase-ai-course/800/450', 'ai-teaching,rag,profile,knowledge-graph,demo', 2, 1, 4860, 7, NOW() - INTERVAL '80 days');

INSERT INTO section (id, course_id, title, sort, created_at) VALUES
  (88401, 88301, '大模型基础与提示工程', 1, NOW() - INTERVAL '75 days'),
  (88402, 88301, '向量检索与 RAG 流程', 2, NOW() - INTERVAL '72 days'),
  (88403, 88301, '证据链回答与知识图谱', 3, NOW() - INTERVAL '69 days'),
  (88404, 88301, '学习画像与教师干预', 4, NOW() - INTERVAL '66 days');

INSERT INTO resource (id, course_id, section_id, type, url, size, created_at) VALUES
  (88501, 88301, 88401, 'VIDEO', '/resources/courseware/ai-teaching/section-1.mp4', 214000000, NOW() - INTERVAL '70 days'),
  (88502, 88301, 88402, 'PDF',   '/files/courseware/ai-teaching/rag-workflow.pdf', 4200000, NOW() - INTERVAL '68 days'),
  (88503, 88301, 88403, 'VIDEO', '/resources/courseware/ai-teaching/section-3.mp4', 238000000, NOW() - INTERVAL '65 days'),
  (88504, 88301, 88404, 'PDF',   '/files/courseware/ai-teaching/profile-intervention-checklist.pdf', 3900000, NOW() - INTERVAL '60 days'),
  (88505, 88301, 88401, 'PPT',   '/files/admin-demo/ai-platform-defense-outline.pptx', 8600000, NOW() - INTERVAL '4 days'),
  (88506, 88301, 88402, 'DOC',   '/files/admin-demo/rag-evidence-review-template.docx', 1280000, NOW() - INTERVAL '4 days'),
  (88507, 88301, 88402, 'TXT',   '/files/admin-demo/rag-keyword-list.txt', 64000, NOW() - INTERVAL '3 days'),
  (88508, 88301, 88403, 'MD',    '/files/admin-demo/knowledge-graph-release-notes.md', 96000, NOW() - INTERVAL '3 days'),
  (88509, 88301, 88403, 'IMAGE', '/files/admin-demo/evidence-chain-screenshot.png', 740000, NOW() - INTERVAL '2 days'),
  (88510, 88301, 88404, 'AUDIO', '/files/admin-demo/profile-intervention-brief.mp3', 5600000, NOW() - INTERVAL '2 days'),
  (88511, 88301, 88404, 'SRT',   '/files/admin-demo/profile-intervention-brief.srt', 48000, NOW() - INTERVAL '1 day'),
  (88512, 88301, NULL,  'PDF',   '/files/admin-demo/platform-security-audit-summary.pdf', 2100000, NOW() - INTERVAL '12 hours');

INSERT INTO course_ai_profile (
  id, course_id, enabled, persona_name, persona_description, tone,
  expertise_level, friendliness_level, citation_preference,
  knowledge_outline, response_guidelines, sample_questions,
  created_at, updated_at
) VALUES (
  88601, 88301, TRUE, '演示课 AI 助教',
  '优先基于课程资源、知识图谱和 RAG 片段回答学生问题，回答后给出下一步学习建议。',
  'professional', 4, 4, 5,
  '提示工程、向量检索、RAG、证据链回答、学习画像、教师干预。',
  '先给结论，再引用课程证据，最后给出复习动作；证据不足时直接说明。',
  '["RAG 为什么要做重排？","学习画像如何帮助教师干预？","知识图谱和 RAG 片段有什么区别？"]',
  NOW() - INTERVAL '60 days', NOW()
);

-- Class and enrollment.
INSERT INTO classroom (id, name, code, description, teacher_id, created_at) VALUES
  (88701, 'AI 教学演示班', 'SHOW-AI-01', '毕业设计演示用班级，包含高进度、正常进度和风险学生样例。', 2, NOW() - INTERVAL '75 days');

INSERT INTO class_member (id, class_id, user_id, role, joined_at) VALUES
  (88801, 88701, 2, 'TEACHER', NOW() - INTERVAL '75 days'),
  (88802, 88701, 3, 'STUDENT', NOW() - INTERVAL '74 days'),
  (88803, 88701, 7, 'STUDENT', NOW() - INTERVAL '74 days'),
  (88804, 88701, 8, 'STUDENT', NOW() - INTERVAL '73 days'),
  (88805, 88701, 9, 'STUDENT', NOW() - INTERVAL '73 days'),
  (88806, 88701, 13, 'STUDENT', NOW() - INTERVAL '70 days'),
  (88807, 88701, 10, 'STUDENT', NOW() - INTERVAL '70 days'),
  (88808, 88701, 12, 'STUDENT', NOW() - INTERVAL '69 days');

INSERT INTO enroll (id, user_id, course_id, created_at) VALUES
  (89001, 3, 88301, NOW() - INTERVAL '74 days'),
  (89002, 7, 88301, NOW() - INTERVAL '74 days'),
  (89003, 8, 88301, NOW() - INTERVAL '73 days'),
  (89004, 9, 88301, NOW() - INTERVAL '73 days'),
  (89005, 13, 88301, NOW() - INTERVAL '70 days'),
  (89006, 10, 88301, NOW() - INTERVAL '70 days'),
  (89007, 12, 88301, NOW() - INTERVAL '69 days');

INSERT INTO favorite (id, user_id, course_id, created_at) VALUES
  (88901, 3, 88301, NOW() - INTERVAL '20 days'),
  (88902, 7, 88301, NOW() - INTERVAL '19 days'),
  (88903, 10, 88301, NOW() - INTERVAL '7 days'),
  (88904, 12, 88301, NOW() - INTERVAL '4 days');

-- Knowledge points, graph and learning paths.
INSERT INTO knowledge_point (id, section_id, course_id, name, description, difficulty, prerequisites, estimated_minutes, tags, sort, created_at) VALUES
  (89101, 88401, 88301, '系统提示词', '限定 AI 助教角色、回答边界和输出格式。', 2, NULL, 18, 'prompt,assistant', 1, NOW() - INTERVAL '60 days'),
  (89102, 88402, 88301, '向量检索', '将问题和课程片段编码为向量后做语义召回。', 3, ARRAY[89101], 24, 'rag,embedding', 2, NOW() - INTERVAL '58 days'),
  (89103, 88402, 88301, '重排策略', '对召回片段做二次排序，提升证据密度。', 4, ARRAY[89102], 26, 'rag,rerank', 3, NOW() - INTERVAL '56 days'),
  (89104, 88403, 88301, '证据链回答', '让回答同时给出原文依据和概念结构。', 4, ARRAY[89102], 28, 'evidence,kg', 4, NOW() - INTERVAL '54 days'),
  (89105, 88404, 88301, '学习画像', '把学习时长、活跃度、完成率和弱点汇总为可解释指标。', 3, NULL, 22, 'profile,analytics', 5, NOW() - INTERVAL '52 days');

INSERT INTO knowledge_entity (id, course_id, section_id, resource_id, name, type, description, importance, embedding, created_at, updated_at) VALUES
  (89201, 88301, 88402, 88502, 'RAG', 'CONCEPT', '检索增强生成流程，先召回课程证据，再生成受控回答。', 5, '[0.11,0.12,0.13]', NOW() - INTERVAL '50 days', NOW()),
  (89202, 88301, 88402, 88502, '向量检索', 'TECHNIQUE', '通过向量相似度匹配语义相关课程片段。', 5, '[0.12,0.13,0.14]', NOW() - INTERVAL '50 days', NOW()),
  (89203, 88301, 88403, 88503, '证据链', 'CONCEPT', '回答中展示原文片段、知识实体和来源链接。', 5, '[0.13,0.14,0.15]', NOW() - INTERVAL '49 days', NOW()),
  (89204, 88301, 88404, 88504, '学习画像', 'CONCEPT', '由学习行为、完成率、错题和 AI 会话组成的学生状态快照。', 4, '[0.14,0.15,0.16]', NOW() - INTERVAL '48 days', NOW()),
  (89205, 88301, 88404, 88504, '教师干预', 'ACTION', '基于风险原因和薄弱知识点给出跟进建议。', 4, '[0.15,0.16,0.17]', NOW() - INTERVAL '47 days', NOW());

INSERT INTO knowledge_relation (id, source_id, target_id, relation_type, strength, created_at) VALUES
  (89301, 89201, 89202, '依赖', 0.86, NOW() - INTERVAL '45 days'),
  (89302, 89201, 89203, '生成', 0.82, NOW() - INTERVAL '45 days'),
  (89303, 89204, 89205, '支撑', 0.78, NOW() - INTERVAL '44 days'),
  (89304, 89203, 89205, '辅助决策', 0.66, NOW() - INTERVAL '43 days');

INSERT INTO learning_path (id, user_id, course_id, path_type, path_data, total_points, completed_points, ai_reason, ai_confidence, status, started_at, completed_at, created_at, updated_at) VALUES
  (89401, 3, 88301, 'AI_RECOMMENDED',
   '[{"title":"复盘向量检索","sectionId":88402,"status":"COMPLETED"},{"title":"完成证据链自测","sectionId":88403,"status":"IN_PROGRESS"},{"title":"整理学习画像笔记","sectionId":88404,"status":"PENDING"}]'::jsonb,
   3, 1, '林沐最近在召回率和证据链概念上有错题，优先补 RAG 与证据链章节。', 0.86, 'ACTIVE', NOW() - INTERVAL '10 days', NULL, NOW() - INTERVAL '10 days', NOW()),
  (89402, 7, 88301, 'AI_RECOMMENDED',
   '[{"title":"完成 RAG 流程复盘","sectionId":88402,"status":"COMPLETED"},{"title":"拓展教师干预案例","sectionId":88404,"status":"COMPLETED"}]'::jsonb,
   2, 2, '何晴已完成核心章节，适合进入拓展应用。', 0.91, 'ACTIVE', NOW() - INTERVAL '12 days', NULL, NOW() - INTERVAL '12 days', NOW());

INSERT INTO learning_path_progress (id, path_id, knowledge_point_id, section_id, status, score, time_spent_seconds, completed_at, created_at) VALUES
  (89501, 89401, 89102, 88402, 'COMPLETED', 86, 2400, NOW() - INTERVAL '2 days', NOW() - INTERVAL '10 days'),
  (89502, 89401, 89104, 88403, 'IN_PROGRESS', 72, 1800, NULL, NOW() - INTERVAL '8 days'),
  (89503, 89401, 89105, 88404, 'PENDING', NULL, 0, NULL, NOW() - INTERVAL '8 days'),
  (89504, 89402, 89103, 88402, 'COMPLETED', 94, 2100, NOW() - INTERVAL '3 days', NOW() - INTERVAL '12 days'),
  (89505, 89402, 89105, 88404, 'COMPLETED', 91, 1900, NOW() - INTERVAL '1 day', NOW() - INTERVAL '12 days');

-- Learning progress and sessions.
INSERT INTO progress (id, user_id, course_id, section_id, progress, last_learn_at) VALUES
  (89601, 3, 88301, 88401, 100, NOW() - INTERVAL '5 days'),
  (89602, 3, 88301, 88402, 82, NOW() - INTERVAL '2 days'),
  (89603, 3, 88301, 88403, 64, NOW() - INTERVAL '35 minutes'),
  (89604, 3, 88301, 88404, 28, NOW() - INTERVAL '35 minutes'),
  (89605, 7, 88301, 88401, 100, NOW() - INTERVAL '6 days'),
  (89606, 7, 88301, 88402, 100, NOW() - INTERVAL '4 days'),
  (89607, 7, 88301, 88403, 94, NOW() - INTERVAL '1 day'),
  (89608, 7, 88301, 88404, 86, NOW() - INTERVAL '18 minutes'),
  (89609, 8, 88301, 88401, 92, NOW() - INTERVAL '8 days'),
  (89610, 8, 88301, 88402, 55, NOW() - INTERVAL '9 hours'),
  (89611, 8, 88301, 88403, 24, NOW() - INTERVAL '9 hours'),
  (89612, 9, 88301, 88401, 100, NOW() - INTERVAL '4 days'),
  (89613, 9, 88301, 88402, 76, NOW() - INTERVAL '3 hours'),
  (89614, 9, 88301, 88403, 51, NOW() - INTERVAL '3 hours'),
  (89615, 13, 88301, 88401, 74, NOW() - INTERVAL '1 day'),
  (89616, 13, 88301, 88402, 38, NOW() - INTERVAL '1 day'),
  (89617, 10, 88301, 88401, 100, NOW() - INTERVAL '2 days'),
  (89618, 10, 88301, 88402, 88, NOW() - INTERVAL '55 minutes'),
  (89619, 10, 88301, 88403, 73, NOW() - INTERVAL '55 minutes'),
  (89620, 12, 88301, 88401, 61, NOW() - INTERVAL '2 days'),
  (89621, 12, 88301, 88402, 19, NOW() - INTERVAL '2 days');

INSERT INTO study_session (id, user_id, course_id, section_id, resource_id, source, status, start_at, end_at, duration_seconds, created_at, updated_at) VALUES
  (89701, 3, 88301, 88403, 88503, 'resource:section-3.mp4', 'COMPLETED', NOW() - INTERVAL '2 days 1 hour', NOW() - INTERVAL '2 days 20 minutes', 2400, NOW() - INTERVAL '2 days 1 hour', NOW() - INTERVAL '2 days 20 minutes'),
  (89702, 3, 88301, 88404, 88504, 'resource:profile-checklist.pdf', 'ACTIVE', NOW() - INTERVAL '35 minutes', NULL, 1260, NOW() - INTERVAL '35 minutes', NOW()),
  (89703, 7, 88301, 88404, 88504, 'resource:profile-checklist.pdf', 'COMPLETED', NOW() - INTERVAL '1 day 2 hours', NOW() - INTERVAL '1 day 90 minutes', 1800, NOW() - INTERVAL '1 day 2 hours', NOW() - INTERVAL '1 day 90 minutes'),
  (89704, 8, 88301, 88402, 88502, 'resource:rag-workflow.pdf', 'PAUSED', NOW() - INTERVAL '9 hours', NOW() - INTERVAL '8 hours 30 minutes', 1800, NOW() - INTERVAL '9 hours', NOW() - INTERVAL '8 hours 30 minutes'),
  (89705, 13, 88301, 88402, 88502, 'resource:rag-workflow.pdf', 'COMPLETED', NOW() - INTERVAL '1 day 3 hours', NOW() - INTERVAL '1 day 2 hours 20 minutes', 2400, NOW() - INTERVAL '1 day 3 hours', NOW() - INTERVAL '1 day 2 hours 20 minutes'),
  (89706, 10, 88301, 88403, 88503, 'resource:section-3.mp4', 'ACTIVE', NOW() - INTERVAL '55 minutes', NULL, 1740, NOW() - INTERVAL '55 minutes', NOW()),
  (89707, 12, 88301, 88401, 88501, 'resource:section-1.mp4', 'COMPLETED', NOW() - INTERVAL '2 days 4 hours', NOW() - INTERVAL '2 days 3 hours 40 minutes', 1200, NOW() - INTERVAL '2 days 4 hours', NOW() - INTERVAL '2 days 3 hours 40 minutes'),
  (89708, 12, 88301, 88402, 88502, 'resource:rag-workflow.pdf', 'PAUSED', NOW() - INTERVAL '2 days 2 hours', NOW() - INTERVAL '2 days 1 hour 45 minutes', 900, NOW() - INTERVAL '2 days 2 hours', NOW() - INTERVAL '2 days 1 hour 45 minutes');

INSERT INTO video_progress (id, user_id, resource_id, course_id, play_position, duration, completed, updated_at) VALUES
  (89801, 3, 88503, 88301, 620, 1260, FALSE, NOW() - INTERVAL '35 minutes'),
  (89802, 7, 88503, 88301, 1250, 1260, TRUE, NOW() - INTERVAL '1 day'),
  (89803, 8, 88501, 88301, 420, 1180, FALSE, NOW() - INTERVAL '9 hours'),
  (89804, 13, 88501, 88301, 860, 1180, FALSE, NOW() - INTERVAL '1 day'),
  (89805, 10, 88503, 88301, 780, 1260, FALSE, NOW() - INTERVAL '55 minutes'),
  (89806, 12, 88501, 88301, 1180, 1180, TRUE, NOW() - INTERVAL '2 days');

-- Assignments and grading.
INSERT INTO assignment (id, course_id, class_id, title, description, deadline, created_at) VALUES
  (89901, 88301, 88701, 'RAG 证据链分析作业', '选择一个学生问题，写出召回片段、知识实体和最终回答之间的对应关系。', NOW() + INTERVAL '2 days', NOW() - INTERVAL '7 days'),
  (89902, 88301, 88701, '学习画像干预方案', '基于班级学情面板，为一名风险学生设计 3 条干预动作。', NOW() + INTERVAL '5 days', NOW() - INTERVAL '3 days');

INSERT INTO submission (id, assignment_id, user_id, content, attachment, score, ai_comment, created_at, graded_at) VALUES
  (90001, 89901, 3, '我把问题“RAG 为什么需要重排”拆成检索证据、概念实体和生成回答三部分，并说明了每一步的作用。', 'https://cdn.example.edu/showcase/rag-evidence-limu.pdf', 86, '结构完整，建议补充一个低相关片段被重排过滤的例子。', NOW() - INTERVAL '2 days', NOW() - INTERVAL '1 day 20 hours'),
  (90002, 89901, 7, '我补充了向量召回、重排和证据链展示的完整链路，并对比了只用关键词检索的缺陷。', 'https://cdn.example.edu/showcase/rag-evidence-heqing.pdf', 94, '论证充分，案例清晰，可以作为优秀样例展示。', NOW() - INTERVAL '2 days 3 hours', NOW() - INTERVAL '2 days'),
  (90003, 89901, 8, '我说明了 RAG 需要先找到资料再回答，但重排部分还没有展开。', 'https://cdn.example.edu/showcase/rag-evidence-wuyuan.pdf', 67, '核心流程基本正确，重排和证据可信度需要继续补充。', NOW() - INTERVAL '1 day 8 hours', NOW() - INTERVAL '1 day 6 hours'),
  (90004, 89902, 9, '我选择吴远作为干预对象，设计了错题讲评、资源推送和测验复盘三步。', NULL, NULL, NULL, NOW() - INTERVAL '4 hours', NULL),
  (90005, 89901, 13, '我整理了提示词、检索和生成三个环节，但证据来源标注还不完整。', 'https://cdn.example.edu/showcase/rag-evidence-yanke.pdf', 72, '已经抓住主线，建议补充来源页码和知识实体。', NOW() - INTERVAL '20 hours', NOW() - INTERVAL '16 hours'),
  (90006, 89901, 10, '我用表格说明检索、重排、生成与知识图谱之间的关系，并补充了错误案例。', 'https://cdn.example.edu/showcase/rag-evidence-qianzhuo.pdf', 90, '结构清晰，可作为同伴互评参考。', NOW() - INTERVAL '18 hours', NOW() - INTERVAL '15 hours'),
  (90007, 89901, 12, '我只完成了检索流程部分，暂时没有说明重排。', NULL, 52, '需要补交重排策略与证据链说明。', NOW() - INTERVAL '12 hours', NOW() - INTERVAL '10 hours'),
  (90008, 89902, 10, '我选择唐禾作为风险对象，给出视频回看、随堂测验和私信提醒三步干预。', NULL, NULL, NULL, NOW() - INTERVAL '1 hour', NULL);

INSERT INTO assignment_audit (
  id, assignment_id, submission_id, operator_id, action, source,
  before_score, after_score, before_state, after_state, message,
  ai_used, created_at
) VALUES
  (90101, 89901, 90001, 2, 'GRADE', 'AI_ASSISTED', NULL, 86, 'SUBMITTED', 'GRADED', 'AI 先给出 84 分，教师复核后调整为 86 分。', TRUE, NOW() - INTERVAL '1 day 20 hours'),
  (90102, 89901, 90002, 2, 'GRADE', 'MANUAL', NULL, 94, 'SUBMITTED', 'GRADED', '优秀样例，课堂展示时可引用。', FALSE, NOW() - INTERVAL '2 days'),
  (90103, 89901, 90003, 2, 'GRADE', 'AI_ASSISTED', NULL, 67, 'SUBMITTED', 'GRADED', '需要补交重排策略说明。', TRUE, NOW() - INTERVAL '1 day 6 hours'),
  (90104, 89901, 90005, 2, 'GRADE', 'AI_ASSISTED', NULL, 72, 'SUBMITTED', 'GRADED', '来源标注缺失，建议回看证据链章节。', TRUE, NOW() - INTERVAL '16 hours'),
  (90105, 89901, 90007, 2, 'GRADE', 'AI_ASSISTED', NULL, 52, 'SUBMITTED', 'GRADED', '低于预警线，已加入教师干预队列。', TRUE, NOW() - INTERVAL '10 hours');

-- Quiz.
INSERT INTO quiz (id, course_id, class_id, section_id, title, description, duration_minutes, start_at, end_at, status, shuffle_questions, created_by, created_at) VALUES
  (91401, 88301, 88701, 88402, 'RAG 流程随堂测验', '用于检查学生是否理解向量检索、重排和证据链。', 25, NOW() - INTERVAL '2 days', NOW() + INTERVAL '5 days', 'PUBLISHED', FALSE, 2, NOW() - INTERVAL '2 days');

INSERT INTO quiz_question (id, quiz_id, type, content, options, answer, score, sort) VALUES
  (91501, 91401, 'SINGLE', 'RAG 流程中，重排主要解决什么问题？', '["扩大数据库容量","提升候选证据相关性","替代课程资源","生成学生画像"]'::jsonb, '"B"'::jsonb, 10, 1),
  (91502, 91401, 'MULTI', '证据链回答通常应该包含哪些内容？', '["课程原文片段","关联知识实体","来源或章节位置","无来源的扩展想象"]'::jsonb, '["A","B","C"]'::jsonb, 10, 2),
  (91503, 91401, 'SHORT', '请用一句话说明学习画像为什么能帮助教师干预。', '[]'::jsonb, '"学习画像把学习行为汇总为可解释信号，帮助教师定位风险和下一步动作。"'::jsonb, 10, 3);

INSERT INTO quiz_attempt (id, quiz_id, user_id, answers, score, status, started_at, submitted_at) VALUES
  (91601, 91401, 3, '{"91501":"B","91502":["A","B","C"],"91503":"学习画像能把学生行为转成风险提示。"}'::jsonb, 88, 'SUBMITTED', NOW() - INTERVAL '1 day', NOW() - INTERVAL '23 hours'),
  (91602, 91401, 7, '{"91501":"B","91502":["A","B","C"],"91503":"画像让教师知道谁需要补救以及补什么。"}'::jsonb, 96, 'SUBMITTED', NOW() - INTERVAL '1 day 2 hours', NOW() - INTERVAL '1 day 1 hour'),
  (91603, 91401, 8, '{"91501":"A","91502":["A"],"91503":"可以看进度。"}'::jsonb, 58, 'SUBMITTED', NOW() - INTERVAL '12 hours', NOW() - INTERVAL '11 hours'),
  (91604, 91401, 9, '{"91501":"B"}'::jsonb, NULL, 'IN_PROGRESS', NOW() - INTERVAL '18 minutes', NULL),
  (91605, 91401, 13, '{"91501":"B","91502":["A","C"],"91503":"教师可以看到薄弱点。"}'::jsonb, 72, 'SUBMITTED', NOW() - INTERVAL '8 hours', NOW() - INTERVAL '7 hours 30 minutes'),
  (91606, 91401, 10, '{"91501":"B","91502":["A","B","C"],"91503":"学习画像把多个行为指标合并成干预依据。"}'::jsonb, 92, 'SUBMITTED', NOW() - INTERVAL '3 hours', NOW() - INTERVAL '2 hours 30 minutes'),
  (91607, 91401, 12, '{"91501":"C","91502":["A"],"91503":"能看学习。"}'::jsonb, 46, 'SUBMITTED', NOW() - INTERVAL '1 hour', NOW() - INTERVAL '45 minutes');

-- Activity, comments, rating, notices and messages.
INSERT INTO class_activity_log (id, class_id, course_id, user_id, activity_type, title, summary, payload, importance, occurred_at, created_at) VALUES
  (90201, 88701, 88301, 3, 'ASSIGNMENT_SUBMITTED', '林沐提交 RAG 证据链分析作业', '作业已完成批改，建议补充重排案例。', '{"assignmentId":89901,"submissionId":90001}', 4, NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),
  (90202, 88701, 88301, 8, 'QUIZ_RISK', '吴远测验低于预警线', 'RAG 随堂测验得分 58，需要复盘重排与证据链。', '{"quizId":91401,"score":58}', 5, NOW() - INTERVAL '11 hours', NOW() - INTERVAL '11 hours'),
  (90203, 88701, 88301, 2, 'TEACHER_INTERVENTION', '教师生成干预建议', '已为吴远生成错题讲评和资源推送方案。', '{"userId":8,"courseId":88301}', 5, NOW() - INTERVAL '3 hours', NOW() - INTERVAL '3 hours'),
  (90204, 88701, 88301, 7, 'SECTION_COMPLETED', '何晴完成学习画像章节', '学习画像与教师干预章节进度达到 86%。', '{"sectionId":88404,"progress":86}', 3, NOW() - INTERVAL '18 minutes', NOW() - INTERVAL '18 minutes'),
  (90205, 88701, 88301, 12, 'INACTIVE_RISK', '唐禾连续 2 天未继续学习', '学习路径停留在向量检索章节，建议教师私信提醒。', '{"userId":12,"inactiveDays":2}', 5, NOW() - INTERVAL '2 hours', NOW() - INTERVAL '2 hours'),
  (90206, 88701, 88301, 10, 'ASSIGNMENT_SUBMITTED', '钱卓提交学习画像干预方案', '有 1 份新作业等待教师评分。', '{"assignmentId":89902,"submissionId":90008}', 4, NOW() - INTERVAL '1 hour', NOW() - INTERVAL '1 hour'),
  (90207, NULL, NULL, 1, 'ADMIN_USER_REVIEW', '管理员复核演示账号状态', '已确认 admin_demo、teacher_demo、student_demo 可登录，pending_demo 保持停用样例。', '{"enabledUsers":[1,2,3],"disabledUsers":[16]}', 4, NOW() - INTERVAL '50 minutes', NOW() - INTERVAL '50 minutes'),
  (90208, NULL, 88301, 1, 'ADMIN_RESOURCE_AUDIT', '管理员完成课程资源巡检', '演示课程已覆盖 VIDEO、PDF、PPT、DOC、TXT、MD、IMAGE、AUDIO、SRT 等资源类型。', '{"courseId":88301,"resourceCount":12,"types":["VIDEO","PDF","PPT","DOC","TXT","MD","IMAGE","AUDIO","SRT"]}', 4, NOW() - INTERVAL '42 minutes', NOW() - INTERVAL '42 minutes'),
  (90209, NULL, NULL, 1, 'ADMIN_SETTINGS_UPDATED', '管理员更新平台演示配置', '系统设置已切换为答辩演示环境，AI 功能与注册入口保持开启，维护模式关闭。', '{"allowRegistration":true,"enableAI":true,"maintenanceMode":false}', 3, NOW() - INTERVAL '30 minutes', NOW() - INTERVAL '30 minutes'),
  (90210, NULL, 88301, 1, 'ADMIN_AUDIT_PASS', '演示数据完整性检查通过', '后台统计、用户队列、日志队列、资源治理和系统配置均已准备。', '{"checks":["stats","users","logs","resources","settings"],"status":"PASS"}', 5, NOW() - INTERVAL '15 minutes', NOW() - INTERVAL '15 minutes');

INSERT INTO comment (id, course_id, user_id, content, created_at) VALUES
  (90301, 88301, 3, '证据链里同时展示原文和知识实体后，复习路径清楚很多。', NOW() - INTERVAL '1 day'),
  (90302, 88301, 7, '学习画像章节对教师端分析页很有帮助，能直接看到风险原因。', NOW() - INTERVAL '12 hours'),
  (90303, 88301, 8, '重排策略还需要老师再讲一次，我容易把召回和重排混在一起。', NOW() - INTERVAL '9 hours'),
  (90304, 88301, 10, '知识图谱节点和讲义片段能互相跳转的话，复习会更顺。', NOW() - INTERVAL '4 hours'),
  (90305, 88301, 12, '我需要一个更短的 RAG 流程复习清单。', NOW() - INTERVAL '2 hours');

INSERT INTO comment_like (id, comment_id, user_id, created_at) VALUES
  (90401, 90301, 7, NOW() - INTERVAL '20 hours'),
  (90402, 90303, 2, NOW() - INTERVAL '8 hours'),
  (90403, 90304, 3, NOW() - INTERVAL '3 hours'),
  (90404, 90304, 7, NOW() - INTERVAL '3 hours'),
  (90405, 90305, 2, NOW() - INTERVAL '1 hour'),
  (90406, 90305, 8, NOW() - INTERVAL '1 hour');

INSERT INTO course_rating (id, course_id, user_id, score, created_at, updated_at) VALUES
  (90501, 88301, 3, 5, NOW() - INTERVAL '3 days', NOW() - INTERVAL '3 days'),
  (90502, 88301, 7, 5, NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),
  (90503, 88301, 9, 4, NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day'),
  (90504, 88301, 10, 5, NOW() - INTERVAL '12 hours', NOW() - INTERVAL '12 hours'),
  (90505, 88301, 12, 3, NOW() - INTERVAL '6 hours', NOW() - INTERVAL '6 hours');

INSERT INTO notice (id, title, content, created_at, created_by, priority) VALUES
  (90601, '演示课测验与作业已开放', 'AI 教学平台演示课已开放 RAG 随堂测验和证据链分析作业，请同学在本周内完成。', NOW() - INTERVAL '2 days', 2, 'HIGH'),
  (90602, '教师端学情分析已更新', '本次更新补充学习画像、知识图谱和 RAG 证据链相关统计，可在教师端数据分析页查看。', NOW() - INTERVAL '6 hours', 2, 'NORMAL'),
  (90603, '后台治理演示数据已准备', '管理员可查看用户启停、资源类型覆盖、日志队列、系统配置和课程治理样例。', NOW() - INTERVAL '35 minutes', 1, 'HIGH'),
  (90604, '资源巡检通过', '演示课程已补齐多类型资源，后台资源页可按课程、章节和资源类型筛选查看。', NOW() - INTERVAL '25 minutes', 1, 'NORMAL');

INSERT INTO notification (id, user_id, type, title, content, link, is_read, created_at, read_at) VALUES
  (90610, 3, 'quiz', 'RAG 随堂测验已发布', '请完成 RAG 流程随堂测验，系统会同步到学习画像。', '/quiz/91401/attempt', FALSE, NOW() - INTERVAL '2 days', NULL),
  (90611, 8, 'intervention', '收到教师复习建议', '请优先复盘“重排策略”和“证据链回答”两个知识点。', '/learning-path', FALSE, NOW() - INTERVAL '3 hours', NULL),
  (90612, 2, 'submission', '有 1 份作业待批改', '学习画像干预方案收到新的提交，等待教师评分。', '/teach/assignments/89902', FALSE, NOW() - INTERVAL '4 hours', NULL),
  (90613, 13, 'assignment', '作业已批改', 'RAG 证据链分析作业已完成批改，建议补充来源页码。', '/assignments', FALSE, NOW() - INTERVAL '16 hours', NULL),
  (90614, 10, 'course', '学习路径已更新', '你已完成核心测验，系统推荐进入教师干预案例拓展。', '/learning-path?courseId=88301', FALSE, NOW() - INTERVAL '2 hours', NULL),
  (90615, 12, 'intervention', '收到学习提醒', '你在向量检索章节停留较久，请先完成 6 分钟复习播客。', '/podcasts', FALSE, NOW() - INTERVAL '1 hour', NULL),
  (90616, 2, 'risk', '新增 1 名高风险学生', '唐禾测验 46 分且 2 天未继续学习，建议今天跟进。', '/teach/analytics', FALSE, NOW() - INTERVAL '45 minutes', NULL),
  (90617, 1, 'audit', '演示数据已准备', '演示课程、班级、测验和 RAG 数据已补齐。', '/admin/dashboard', FALSE, NOW() - INTERVAL '30 minutes', NULL),
  (90618, 7, 'achievement', '获得 RAG 入门者成就', '你已完成 RAG 随堂测验并达成成就条件。', '/achievements', TRUE, NOW() - INTERVAL '1 day', NOW() - INTERVAL '20 hours'),
  (90619, 1, 'admin', '用户队列已更新', '后台用户列表包含启用、停用、教师、学生、待分配角色样例，可用于演示筛选。', '/admin/users', FALSE, NOW() - INTERVAL '20 minutes', NULL),
  (90620, 1, 'admin', '资源治理样例已更新', '课程资源已补齐 9 种类型，资源管理页可直接演示筛选和编辑入口。', '/admin/resources', FALSE, NOW() - INTERVAL '18 minutes', NULL),
  (90621, 1, 'admin', '系统配置样例已更新', '平台名称、联系邮箱、AI 开关和维护模式已写入演示配置。', '/admin/settings', FALSE, NOW() - INTERVAL '15 minutes', NULL);

INSERT INTO direct_message (id, sender_id, receiver_id, content, is_read, created_at) VALUES
  (92001, 8, 2, '老师，我对“召回”和“重排”的区别还是不太确定。', TRUE, NOW() - INTERVAL '8 hours'),
  (92002, 2, 8, '你可以先看 RAG 流程图，再完成错题里的第 2 题，我已经给你推送复习路径。', FALSE, NOW() - INTERVAL '7 hours 45 minutes'),
  (92003, 3, 2, '我在证据链作业里补充了来源标注，麻烦老师看一下是否符合要求。', FALSE, NOW() - INTERVAL '2 hours'),
  (92004, 2, 12, '我看到你的测验卡在重排策略上，先听 6 分钟复习音频，再把错题本第一题重做一次。', FALSE, NOW() - INTERVAL '40 minutes'),
  (92005, 10, 2, '老师，我提交了干预方案，里面加入了唐禾的学习路径数据。', FALSE, NOW() - INTERVAL '25 minutes');

-- Podcast, wrong questions, RAG document and achievement.
INSERT INTO podcast (id, user_id, course_id, section_id, title, script, audio_url, status, duration_seconds, review_comment, reviewed_at, created_at, updated_at) VALUES
  (90701, 2, 88301, 88402, 'RAG 流程 6 分钟复习', '本期播客用检索、重排、生成三个步骤复盘 RAG，并解释证据链为什么能提升可信度。', 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3', 'completed', 372, '适合课前复习播放。', NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day 2 hours', NOW() - INTERVAL '1 day'),
  (90702, 3, 88301, 88403, '林沐的证据链复盘', '学生围绕证据链和知识实体整理的口头复习稿。', 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3', 'pending_review', 286, NULL, NULL, NOW() - INTERVAL '6 hours', NOW() - INTERVAL '6 hours');

INSERT INTO achievement (id, code, name, description, icon, category, threshold, rarity, points) VALUES
  (90801, 'SHOWCASE_RAG_STARTER', 'RAG 入门者', '完成 RAG 流程章节和随堂测验。', 'sparkles', 'course', 1, 'rare', 80);

INSERT INTO user_achievement (id, user_id, achievement_id, progress, unlocked, unlocked_at) VALUES
  (90901, 7, 90801, 100, TRUE, NOW() - INTERVAL '1 day'),
  (90902, 3, 90801, 80, FALSE, NULL),
  (90903, 8, 90801, 45, FALSE, NULL),
  (90904, 10, 90801, 100, TRUE, NOW() - INTERVAL '2 hours'),
  (90905, 13, 90801, 70, FALSE, NULL),
  (90906, 12, 90801, 35, FALSE, NULL);

INSERT INTO wrong_question (id, user_id, course_id, assignment_id, question_content, correct_answer, user_answer, explanation, mastered, review_count, created_at, last_reviewed_at) VALUES
  (91001, 8, 88301, 89901, 'RAG 流程中重排的作用是什么？', '对召回片段做二次排序，把最能回答问题的证据放在前面。', '扩大数据库容量。', '召回负责找候选，重排负责筛出更相关的证据。', FALSE, 2, NOW() - INTERVAL '11 hours', NOW() - INTERVAL '3 hours'),
  (91002, 3, 88301, 89901, '证据链回答应包含哪些来源？', '课程原文片段、知识实体和来源位置。', '原文片段和知识实体。', '还应补充章节或资源来源，方便回看。', TRUE, 3, NOW() - INTERVAL '1 day', NOW() - INTERVAL '2 hours'),
  (91003, 12, 88301, 89901, 'RAG 中检索和重排的先后顺序是什么？', '先检索候选片段，再对候选片段重排。', '先生成答案，再检索资料。', 'RAG 的回答必须先获得课程上下文，生成阶段不能凭空扩展。', FALSE, 1, NOW() - INTERVAL '45 minutes', NULL),
  (91004, 13, 88301, 89901, '学习画像至少应包含哪些信号？', '进度、活跃度、测验、错题和作业表现。', '只需要学习时长。', '单一时长无法解释风险，需要多个证据互相印证。', FALSE, 1, NOW() - INTERVAL '7 hours', NOW() - INTERVAL '6 hours');

INSERT INTO document (id, user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count, upload_time) VALUES
  (91101, 2, 88301, 88701, 'course', 'RAG流程与证据链演示讲义.pdf', 'pdf', 'https://cdn.example.edu/showcase/rag-evidence-handout.pdf', '/demo/showcase/rag-evidence-handout.pdf', 'READY', 3, NOW() - INTERVAL '2 days');

INSERT INTO document_chunk (id, document_id, chunk_index, page_no, content) VALUES
  (91201, 91101, 0, 1, 'RAG 的核心流程是检索、重排和生成。检索负责找到候选片段，重排负责提高证据相关性，生成负责在受控上下文中回答。'),
  (91202, 91101, 1, 2, '证据链回答需要展示课程原文片段、知识实体和来源位置，方便教师判断答案是否可靠。'),
  (91203, 91101, 2, 3, '学习画像将学习时长、进度、测验和错题汇总为可解释信号，帮助教师做干预决策。');

INSERT INTO document_chunk_embedding (id, chunk_id, embedding, subject, grade, tags) VALUES
  (91301, 91201, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, 'AI教学', '本科', 'rag,rerank'),
  (91302, 91202, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, 'AI教学', '本科', 'evidence,knowledge-graph'),
  (91303, 91203, ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, 'AI教学', '本科', 'learning-profile,intervention');

INSERT INTO qa_chunk (
  id, source, owner_id, course_id, class_id, visibility, content,
  embedding, meta, created_at, updated_at
) VALUES
  (92201, 'document', 2, 88301, 88701, 'course', 'RAG 的核心流程是检索、重排和生成。检索负责找到候选片段，重排负责提高证据相关性。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":91101,"chunkId":91201,"topic":"RAG流程"}'::jsonb, NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),
  (92202, 'document', 2, 88301, 88701, 'course', '证据链回答需要展示课程原文片段、知识实体和来源位置，方便教师判断答案是否可靠。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"documentId":91101,"chunkId":91202,"topic":"证据链"}'::jsonb, NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),
  (92203, 'note', 8, 88301, 88701, 'private', '我经常把召回和重排混在一起：召回是找候选，重排是把最相关的证据放到前面。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"userId":8,"topic":"错题复盘"}'::jsonb, NOW() - INTERVAL '3 hours', NOW() - INTERVAL '3 hours'),
  (92204, 'note', 12, 88301, 88701, 'private', '学习画像不是只看时长，还要看测验、作业、错题和活跃度。', ('[' || array_to_string(array_fill(0, ARRAY[1536]), ',') || ']')::vector, '{"userId":12,"topic":"画像复盘"}'::jsonb, NOW() - INTERVAL '45 minutes', NOW() - INTERVAL '45 minutes');

-- Knowledge mastery and analytics signals.
INSERT INTO knowledge_mastery (id, user_id, course_id, section_id, knowledge_point_id, mastery_score, study_seconds, correct_count, wrong_count, review_count, last_source, last_event_at, created_at, updated_at) VALUES
  (91701, 3, 88301, 88402, 89102, 82, 4200, 5, 1, 2, 'QUIZ', NOW() - INTERVAL '23 hours', NOW() - INTERVAL '10 days', NOW()),
  (91702, 3, 88301, 88403, 89104, 74, 3600, 4, 2, 3, 'ASSIGNMENT', NOW() - INTERVAL '2 hours', NOW() - INTERVAL '10 days', NOW()),
  (91703, 7, 88301, 88402, 89103, 94, 5100, 7, 0, 1, 'QUIZ', NOW() - INTERVAL '1 day', NOW() - INTERVAL '12 days', NOW()),
  (91704, 8, 88301, 88402, 89103, 48, 2100, 2, 4, 2, 'WRONG_QUESTION', NOW() - INTERVAL '3 hours', NOW() - INTERVAL '8 days', NOW()),
  (91705, 13, 88301, 88403, 89104, 61, 1800, 3, 3, 1, 'ASSIGNMENT', NOW() - INTERVAL '6 hours', NOW() - INTERVAL '6 days', NOW()),
  (91706, 10, 88301, 88403, 89104, 88, 3900, 6, 1, 1, 'QUIZ', NOW() - INTERVAL '2 hours', NOW() - INTERVAL '5 days', NOW()),
  (91707, 10, 88301, 88404, 89105, 79, 2400, 4, 1, 0, 'ASSIGNMENT', NOW() - INTERVAL '1 hour', NOW() - INTERVAL '4 days', NOW()),
  (91708, 12, 88301, 88402, 89102, 37, 1500, 1, 5, 1, 'QUIZ', NOW() - INTERVAL '45 minutes', NOW() - INTERVAL '3 days', NOW()),
  (91709, 12, 88301, 88402, 89103, 29, 900, 1, 4, 0, 'WRONG_QUESTION', NOW() - INTERVAL '45 minutes', NOW() - INTERVAL '3 days', NOW());

INSERT INTO knowledge_mastery_event (id, user_id, course_id, section_id, knowledge_point_id, source_type, source_id, delta_score, payload, event_time, created_at) VALUES
  (91801, 3, 88301, 88402, 89102, 'QUIZ', 91401, 8.5, '{"score":88}'::jsonb, NOW() - INTERVAL '23 hours', NOW() - INTERVAL '23 hours'),
  (91802, 7, 88301, 88402, 89103, 'QUIZ', 91401, 9.6, '{"score":96}'::jsonb, NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day'),
  (91803, 8, 88301, 88402, 89103, 'WRONG_QUESTION', 91001, -4.2, '{"reason":"rerank_confusion"}'::jsonb, NOW() - INTERVAL '3 hours', NOW() - INTERVAL '3 hours'),
  (91804, 13, 88301, 88403, 89104, 'ASSIGNMENT', 89901, 3.2, '{"score":72}'::jsonb, NOW() - INTERVAL '6 hours', NOW() - INTERVAL '6 hours'),
  (91805, 10, 88301, 88403, 89104, 'QUIZ', 91401, 7.4, '{"score":92}'::jsonb, NOW() - INTERVAL '2 hours', NOW() - INTERVAL '2 hours'),
  (91806, 12, 88301, 88402, 89102, 'QUIZ', 91401, -6.8, '{"score":46,"risk":"high"}'::jsonb, NOW() - INTERVAL '45 minutes', NOW() - INTERVAL '45 minutes'),
  (91807, 12, 88301, 88402, 89103, 'WRONG_QUESTION', 91003, -3.5, '{"reason":"order_confusion"}'::jsonb, NOW() - INTERVAL '40 minutes', NOW() - INTERVAL '40 minutes');

INSERT INTO innovation_metric_event (id, teacher_id, user_id, course_id, feature_key, event_type, created_at) VALUES
  (91901, 2, 3, 88301, 'knowledge_graph', 'view', NOW() - INTERVAL '3 days'),
  (91902, 2, 3, 88301, 'ai_assistant', 'ask', NOW() - INTERVAL '2 days'),
  (91903, 2, 7, 88301, 'knowledge_graph', 'view', NOW() - INTERVAL '2 days'),
  (91904, 2, 7, 88301, 'podcast', 'play', NOW() - INTERVAL '1 day'),
  (91905, 2, 8, 88301, 'teacher_copilot', 'intervention_generated', NOW() - INTERVAL '3 hours'),
  (91906, 2, 9, 88301, 'quiz_generation', 'attempt', NOW() - INTERVAL '20 minutes'),
  (91907, 2, 13, 88301, 'ai_assistant', 'ask', NOW() - INTERVAL '7 hours'),
  (91908, 2, 10, 88301, 'knowledge_graph', 'view', NOW() - INTERVAL '4 hours'),
  (91909, 2, 10, 88301, 'teacher_copilot', 'plan_reviewed', NOW() - INTERVAL '1 hour'),
  (91910, 2, 12, 88301, 'podcast', 'play', NOW() - INTERVAL '45 minutes'),
  (91911, 2, 12, 88301, 'teacher_copilot', 'risk_flagged', NOW() - INTERVAL '40 minutes'),
  (91912, 2, 12, 88301, 'ai_assistant', 'ask', NOW() - INTERVAL '35 minutes'),
  (91913, 2, 3, 88301, 'rag_search', 'citation_opened', NOW() - INTERVAL '20 minutes'),
  (91914, 2, 7, 88301, 'quiz_generation', 'result_viewed', NOW() - INTERVAL '10 minutes');

INSERT INTO ai_rerank_metric (id, teacher_id, scene, status, candidate_count, returned_count, adopted, created_at) VALUES
  (92101, 2, 'teacher-home', 'SUCCESS', 18, 6, TRUE, NOW() - INTERVAL '4 hours'),
  (92102, 2, 'course-recommend', 'SUCCESS', 12, 5, TRUE, NOW() - INTERVAL '3 hours'),
  (92103, 2, 'risk-student-intervention', 'SUCCESS', 9, 4, TRUE, NOW() - INTERVAL '40 minutes'),
  (92104, 2, 'rag-search', 'SUCCESS', 7, 4, FALSE, NOW() - INTERVAL '20 minutes');

-- Keep sequences above fixed high ids for later manual inserts.
SELECT setval(pg_get_serial_sequence('users', 'id'), GREATEST((SELECT COALESCE(MAX(id), 1) FROM users), 88299), TRUE);
SELECT setval(pg_get_serial_sequence('course', 'id'), GREATEST((SELECT COALESCE(MAX(id), 1) FROM course), 88399), TRUE);
SELECT setval(pg_get_serial_sequence('section', 'id'), GREATEST((SELECT COALESCE(MAX(id), 1) FROM section), 88499), TRUE);
SELECT setval(pg_get_serial_sequence('resource', 'id'), GREATEST((SELECT COALESCE(MAX(id), 1) FROM resource), 88599), TRUE);
SELECT setval(pg_get_serial_sequence('classroom', 'id'), GREATEST((SELECT COALESCE(MAX(id), 1) FROM classroom), 88799), TRUE);
SELECT setval(pg_get_serial_sequence('assignment', 'id'), GREATEST((SELECT COALESCE(MAX(id), 1) FROM assignment), 89999), TRUE);
SELECT setval(pg_get_serial_sequence('quiz', 'id'), GREATEST((SELECT COALESCE(MAX(id), 1) FROM quiz), 91499), TRUE);

COMMIT;

