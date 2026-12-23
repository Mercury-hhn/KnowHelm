BEGIN;

DO $$
DECLARE
    pwd_hash CONSTANT text := '$2a$10$ysIRjaAQvUmEJoZzl81Iqur4SKus2UqBASWBjjhjovHhIEMhESKty';
    t_chen bigint;
    t_liu bigint;
    s_zhang bigint;
    s_wang bigint;
    s_li bigint;
    s_zhao bigint;
    s_sun bigint;
    s_he bigint;
    c_algo bigint;
    c_python bigint;
    cls_algo bigint;
    cls_python bigint;
    sec_algo_intro bigint;
    sec_algo_graph bigint;
    sec_py_numpy bigint;
    res_algo_pdf bigint;
    res_algo_video bigint;
    res_algo_subtitle bigint;
    res_python_ppt bigint;
    assign_algo bigint;
    assign_python bigint;
    sub_zhang bigint;
    sub_wang bigint;
    quiz_algo bigint;
    quiz_python bigint;
    q1 bigint;
    q2 bigint;
    kp_array bigint[];
    lp_id bigint;
    assistant_session_id bigint;
    doc_id bigint;
    doc_chunk_id bigint;
    asset_id bigint;
    podcast_id bigint;
    entity_algo bigint;
    entity_graph bigint;
    pr_task bigint;
    ach_focus bigint;
    ach_ai bigint;
    uid bigint;
BEGIN
    WITH u AS (
        SELECT id FROM users
        WHERE username IN (
            'chen_hao', 'liu_yan', 'zhang_wei', 'wang_fang',
            'li_ming', 'zhao_min', 'sun_yu', 'he_qiang'
        )
    ),
    c AS (
        SELECT id FROM course
        WHERE teacher_id IN (SELECT id FROM u)
           OR title IN ('数据结构与算法进阶', 'Python数据分析实践')
    ),
    a AS (
        SELECT id FROM assignment
        WHERE course_id IN (SELECT id FROM c)
           OR title IN ('算法复杂度分析作业', '数据清洗实践报告')
    ),
    s AS (
        SELECT id FROM submission
        WHERE assignment_id IN (SELECT id FROM a)
           OR user_id IN (SELECT id FROM u)
    ),
    q AS (
        SELECT id FROM quiz
        WHERE course_id IN (SELECT id FROM c)
           OR title IN ('算法基础随堂测验', 'Python数据处理测验')
    ),
    pr AS (
        SELECT id FROM peer_review_task
        WHERE assignment_id IN (SELECT id FROM a)
    ),
    d AS (
        SELECT id FROM document
        WHERE user_id IN (SELECT id FROM u)
           OR course_id IN (SELECT id FROM c)
    ),
    dc AS (
        SELECT id FROM document_chunk
        WHERE document_id IN (SELECT id FROM d)
    ),
    e AS (
        SELECT id FROM knowledge_entity
        WHERE course_id IN (SELECT id FROM c)
    ),
    lp AS (
        SELECT id FROM learning_path
        WHERE user_id IN (SELECT id FROM u)
           OR course_id IN (SELECT id FROM c)
    ),
    ka AS (
        SELECT id FROM knowledge_asset
        WHERE owner_id IN (SELECT id FROM u)
           OR course_id IN (SELECT id FROM c)
    )
    DELETE FROM peer_review_result
    WHERE task_id IN (SELECT id FROM pr)
       OR submission_id IN (SELECT id FROM s)
       OR reviewer_id IN (SELECT id FROM u);

    WITH u AS (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang')),
    c AS (SELECT id FROM course WHERE teacher_id IN (SELECT id FROM u) OR title IN ('数据结构与算法进阶','Python数据分析实践')),
    a AS (SELECT id FROM assignment WHERE course_id IN (SELECT id FROM c) OR title IN ('算法复杂度分析作业','数据清洗实践报告')),
    s AS (SELECT id FROM submission WHERE assignment_id IN (SELECT id FROM a) OR user_id IN (SELECT id FROM u)),
    pr AS (SELECT id FROM peer_review_task WHERE assignment_id IN (SELECT id FROM a))
    DELETE FROM peer_review_assignment
    WHERE task_id IN (SELECT id FROM pr)
       OR submission_id IN (SELECT id FROM s)
       OR reviewer_id IN (SELECT id FROM u);

    DELETE FROM peer_review_task
    WHERE assignment_id IN (
        SELECT id FROM assignment
        WHERE title IN ('算法复杂度分析作业', '数据清洗实践报告')
    );

    DELETE FROM assignment_audit
    WHERE operator_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR assignment_id IN (SELECT id FROM assignment WHERE title IN ('算法复杂度分析作业', '数据清洗实践报告'))
       OR submission_id IN (
           SELECT s.id FROM submission s
           JOIN assignment a ON a.id = s.assignment_id
           WHERE a.title IN ('算法复杂度分析作业', '数据清洗实践报告')
       );

    DELETE FROM wrong_question
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR assignment_id IN (SELECT id FROM assignment WHERE title IN ('算法复杂度分析作业', '数据清洗实践报告'));

    DELETE FROM quiz_attempt
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR quiz_id IN (SELECT id FROM quiz WHERE title IN ('算法基础随堂测验', 'Python数据处理测验'));
    DELETE FROM quiz_question WHERE quiz_id IN (SELECT id FROM quiz WHERE title IN ('算法基础随堂测验', 'Python数据处理测验'));
    DELETE FROM quiz WHERE title IN ('算法基础随堂测验', 'Python数据处理测验');

    DELETE FROM learning_path_progress
    WHERE learning_path_progress.path_id IN (
        SELECT id FROM learning_path
        WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
           OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'))
    );
    DELETE FROM learning_path
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));

    DELETE FROM knowledge_mastery_event
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM knowledge_mastery
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));

    DELETE FROM knowledge_relation
    WHERE source_id IN (SELECT id FROM knowledge_entity WHERE course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践')))
       OR target_id IN (SELECT id FROM knowledge_entity WHERE course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践')));
    DELETE FROM knowledge_entity WHERE course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));

    DELETE FROM qa_chunk
    WHERE owner_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'))
       OR meta->>'dataset' = 'realistic_usage_accounts';
    DELETE FROM knowledge_asset
    WHERE owner_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));

    DELETE FROM document_chunk_embedding
    WHERE chunk_id IN (
        SELECT dc.id FROM document_chunk dc
        JOIN document d ON d.id = dc.document_id
        WHERE d.file_name IN ('算法课程讲义.pdf', 'Python数据分析资料.docx')
    );
    DELETE FROM document_chunk
    WHERE document_id IN (SELECT id FROM document WHERE file_name IN ('算法课程讲义.pdf', 'Python数据分析资料.docx'));
    DELETE FROM document WHERE file_name IN ('算法课程讲义.pdf', 'Python数据分析资料.docx');

    DELETE FROM ai_assistant_message
    WHERE session_id IN (
        SELECT id FROM ai_assistant_session
        WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
    );
    DELETE FROM ai_assistant_session
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'));

    DELETE FROM podcast
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR title IN ('算法课程课前导学播客', 'Python数据分析复习音频');

    DELETE FROM innovation_metric_event
    WHERE teacher_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan'))
       OR user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'));
    DELETE FROM ai_rerank_metric WHERE teacher_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan'));
    DELETE FROM class_activity_log
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));

    DELETE FROM notification WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'));
    DELETE FROM direct_message
    WHERE sender_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR receiver_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'));
    DELETE FROM notice WHERE created_by IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan'));

    DELETE FROM video_progress
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM study_session
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM progress
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM enroll
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM favorite
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM course_rating
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM comment
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));

    DELETE FROM submission
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR assignment_id IN (SELECT id FROM assignment WHERE title IN ('算法复杂度分析作业', '数据清洗实践报告'));
    DELETE FROM assignment WHERE title IN ('算法复杂度分析作业', '数据清洗实践报告');

    DELETE FROM user_achievement WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'));
    DELETE FROM user_profile WHERE user_id IN (SELECT id FROM users WHERE username IN ('zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'));
    DELETE FROM teacher_profile WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan'));

    DELETE FROM resource WHERE course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM section WHERE course_id IN (SELECT id FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践'));
    DELETE FROM class_member
    WHERE user_id IN (SELECT id FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang'))
       OR class_id IN (SELECT id FROM classroom WHERE code IN ('ALG2026A', 'PY2026B'));
    DELETE FROM classroom WHERE code IN ('ALG2026A', 'PY2026B');
    DELETE FROM course WHERE title IN ('数据结构与算法进阶', 'Python数据分析实践');
    DELETE FROM users WHERE username IN ('chen_hao','liu_yan','zhang_wei','wang_fang','li_ming','zhao_min','sun_yu','he_qiang');

    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('chen.hao@smartlearn.edu.cn', '13921000001', 'chen_hao', pwd_hash, 'TEACHER', '陈昊', '/avatars/teacher-chen.png', now() - interval '80 days')
    RETURNING id INTO t_chen;
    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('liu.yan@smartlearn.edu.cn', '13921000002', 'liu_yan', pwd_hash, 'TEACHER', '刘妍', '/avatars/teacher-liu.png', now() - interval '75 days')
    RETURNING id INTO t_liu;
    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('zhang.wei@smartlearn.edu.cn', '13821000001', 'zhang_wei', pwd_hash, 'STUDENT', '张伟', '/avatars/student-zhang.png', now() - interval '60 days')
    RETURNING id INTO s_zhang;
    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('wang.fang@smartlearn.edu.cn', '13821000002', 'wang_fang', pwd_hash, 'STUDENT', '王芳', '/avatars/student-wang.png', now() - interval '58 days')
    RETURNING id INTO s_wang;
    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('li.ming@smartlearn.edu.cn', '13821000003', 'li_ming', pwd_hash, 'STUDENT', '李明', '/avatars/student-li.png', now() - interval '56 days')
    RETURNING id INTO s_li;
    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('zhao.min@smartlearn.edu.cn', '13821000004', 'zhao_min', pwd_hash, 'STUDENT', '赵敏', '/avatars/student-zhao.png', now() - interval '54 days')
    RETURNING id INTO s_zhao;
    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('sun.yu@smartlearn.edu.cn', '13821000005', 'sun_yu', pwd_hash, 'STUDENT', '孙宇', '/avatars/student-sun.png', now() - interval '52 days')
    RETURNING id INTO s_sun;
    INSERT INTO users (email, phone, username, password_hash, role, nickname, avatar, created_at)
    VALUES ('he.qiang@smartlearn.edu.cn', '13821000006', 'he_qiang', pwd_hash, 'STUDENT', '何强', '/avatars/student-he.png', now() - interval '50 days')
    RETURNING id INTO s_he;

    INSERT INTO course (title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at)
    VALUES ('数据结构与算法进阶', '面向软件工程方向学生的算法分析、图结构和动态规划课程。', '/files/covers/algorithm-course.png', '计算机,算法,考研', t_chen, 1, 1286, 6, now() - interval '45 days')
    RETURNING id INTO c_algo;
    INSERT INTO course (title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at)
    VALUES ('Python数据分析实践', '围绕数据清洗、可视化、统计分析和项目报告的实践课程。', '/files/covers/python-data-course.png', 'Python,数据分析,实践', t_liu, 1, 964, 6, now() - interval '42 days')
    RETURNING id INTO c_python;

    INSERT INTO classroom (name, code, description, teacher_id, created_at)
    VALUES ('软件工程 22-1 班', 'ALG2026A', '算法课程教学班，覆盖作业、测验、互评和预警数据。', t_chen, now() - interval '40 days')
    RETURNING id INTO cls_algo;
    INSERT INTO classroom (name, code, description, teacher_id, created_at)
    VALUES ('数据科学 22-2 班', 'PY2026B', 'Python 数据分析实践班，覆盖资料、项目和课堂互动数据。', t_liu, now() - interval '40 days')
    RETURNING id INTO cls_python;

    INSERT INTO class_member (class_id, user_id, role, joined_at) VALUES
    (cls_algo, t_chen, 'TEACHER', now() - interval '39 days'),
    (cls_algo, s_zhang, 'STUDENT', now() - interval '38 days'),
    (cls_algo, s_wang, 'STUDENT', now() - interval '38 days'),
    (cls_algo, s_li, 'STUDENT', now() - interval '37 days'),
    (cls_python, t_liu, 'TEACHER', now() - interval '39 days'),
    (cls_python, s_zhao, 'STUDENT', now() - interval '38 days'),
    (cls_python, s_sun, 'STUDENT', now() - interval '37 days'),
    (cls_python, s_he, 'STUDENT', now() - interval '37 days');

    INSERT INTO section (course_id, title, sort, created_at)
    VALUES (c_algo, '复杂度分析与递归', 1, now() - interval '39 days')
    RETURNING id INTO sec_algo_intro;
    INSERT INTO section (course_id, title, sort, created_at)
    VALUES (c_algo, '图结构与最短路径', 2, now() - interval '38 days')
    RETURNING id INTO sec_algo_graph;
    INSERT INTO section (course_id, title, sort, created_at)
    VALUES (c_python, 'NumPy 与 Pandas 数据清洗', 1, now() - interval '38 days')
    RETURNING id INTO sec_py_numpy;

    INSERT INTO resource (course_id, section_id, type, url, size, created_at)
    VALUES (c_algo, sec_algo_intro, 'PDF', '/files/demo/algorithm/complexity-notes.pdf', 2457600, now() - interval '36 days')
    RETURNING id INTO res_algo_pdf;
    INSERT INTO resource (course_id, section_id, type, url, size, created_at)
    VALUES (c_algo, sec_algo_graph, 'MP4', '/files/demo/algorithm/graph-shortest-path.mp4', 52428800, now() - interval '35 days')
    RETURNING id INTO res_algo_video;
    INSERT INTO resource (course_id, section_id, type, url, size, created_at)
    VALUES (c_algo, sec_algo_graph, 'VTT', '/files/demo/algorithm/graph-shortest-path.vtt', 16384, now() - interval '35 days')
    RETURNING id INTO res_algo_subtitle;
    INSERT INTO resource (course_id, section_id, type, url, size, created_at)
    VALUES (c_python, sec_py_numpy, 'PPTX', '/files/demo/python/pandas-cleaning.pptx', 3145728, now() - interval '35 days')
    RETURNING id INTO res_python_ppt;

    INSERT INTO course_ai_profile (course_id, persona_name, persona_description, tone, expertise_level, friendliness_level, citation_preference, knowledge_outline, response_guidelines, sample_questions)
    VALUES
    (c_algo, '算法助教 Ada', '强调步骤拆解、复杂度推导和反例说明。', '严谨但鼓励', 5, 4, 2, '复杂度、递归、图算法、动态规划', '回答必须引用课程片段或知识点。', '为什么 Dijkstra 不能处理负权边？'),
    (c_python, '数据分析助教 Lin', '擅长把数据处理流程转成可执行步骤。', '清晰实用', 4, 5, 2, 'Pandas、NumPy、可视化、报告表达', '优先给出表格字段、代码思路和检查项。', '缺失值应该直接删除吗？');

    INSERT INTO enroll (user_id, course_id, created_at)
    SELECT sid, c_algo, now() - interval '34 days' FROM unnest(ARRAY[s_zhang, s_wang, s_li, s_zhao, s_sun, s_he]) AS sid;
    INSERT INTO enroll (user_id, course_id, created_at)
    SELECT sid, c_python, now() - interval '33 days' FROM unnest(ARRAY[s_zhang, s_wang, s_li, s_zhao, s_sun, s_he]) AS sid;

    INSERT INTO progress (user_id, course_id, section_id, progress, last_learn_at) VALUES
    (s_zhang, c_algo, sec_algo_intro, 92, now() - interval '1 day'),
    (s_wang, c_algo, sec_algo_intro, 76, now() - interval '2 days'),
    (s_li, c_algo, sec_algo_graph, 48, now() - interval '5 days'),
    (s_zhao, c_python, sec_py_numpy, 88, now() - interval '1 day'),
    (s_sun, c_python, sec_py_numpy, 63, now() - interval '3 days'),
    (s_he, c_python, sec_py_numpy, 31, now() - interval '9 days');

    INSERT INTO study_session (user_id, course_id, section_id, resource_id, source, status, start_at, end_at, duration_seconds, created_at, updated_at) VALUES
    (s_zhang, c_algo, sec_algo_intro, res_algo_pdf, 'RESOURCE', 'FINISHED', now() - interval '2 days 2 hours', now() - interval '2 days 1 hours 12 minutes', 2880, now() - interval '2 days', now() - interval '2 days'),
    (s_wang, c_algo, sec_algo_graph, res_algo_video, 'VIDEO', 'FINISHED', now() - interval '3 days 3 hours', now() - interval '3 days 2 hours 10 minutes', 3000, now() - interval '3 days', now() - interval '3 days'),
    (s_li, c_algo, sec_algo_graph, res_algo_video, 'VIDEO', 'PAUSED', now() - interval '1 day 1 hours', NULL, 1260, now() - interval '1 day', now() - interval '1 day'),
    (s_zhao, c_python, sec_py_numpy, res_python_ppt, 'RESOURCE', 'FINISHED', now() - interval '2 days 4 hours', now() - interval '2 days 3 hours 20 minutes', 2400, now() - interval '2 days', now() - interval '2 days'),
    (s_sun, c_python, sec_py_numpy, res_python_ppt, 'RESOURCE', 'FINISHED', now() - interval '4 days 2 hours', now() - interval '4 days 1 hours 25 minutes', 2100, now() - interval '4 days', now() - interval '4 days'),
    (s_he, c_python, sec_py_numpy, res_python_ppt, 'RESOURCE', 'ACTIVE', now() - interval '40 minutes', NULL, 900, now() - interval '40 minutes', now() - interval '5 minutes');

    INSERT INTO video_progress (user_id, resource_id, course_id, play_position, duration, completed, updated_at) VALUES
    (s_zhang, res_algo_video, c_algo, 1820, 1800, true, now() - interval '1 day'),
    (s_wang, res_algo_video, c_algo, 1540, 1800, false, now() - interval '2 days'),
    (s_li, res_algo_video, c_algo, 620, 1800, false, now() - interval '1 day');

    INSERT INTO favorite (user_id, course_id, created_at) VALUES
    (s_zhang, c_algo, now() - interval '30 days'),
    (s_wang, c_algo, now() - interval '29 days'),
    (s_zhao, c_python, now() - interval '30 days'),
    (s_sun, c_python, now() - interval '29 days');
    INSERT INTO course_rating (course_id, user_id, score, created_at, updated_at) VALUES
    (c_algo, s_zhang, 5, now() - interval '5 days', now() - interval '5 days'),
    (c_algo, s_wang, 4, now() - interval '6 days', now() - interval '6 days'),
    (c_python, s_zhao, 5, now() - interval '4 days', now() - interval '4 days'),
    (c_python, s_he, 4, now() - interval '7 days', now() - interval '7 days');

    INSERT INTO knowledge_point (section_id, course_id, name, description, difficulty, estimated_minutes, tags, sort)
    VALUES
    (sec_algo_intro, c_algo, '时间复杂度', '用大 O 表示法分析算法增长趋势。', 2, 35, 'complexity', 1),
    (sec_algo_graph, c_algo, 'Dijkstra 最短路径', '非负权图上的单源最短路径算法。', 4, 60, 'graph', 2),
    (sec_py_numpy, c_python, 'Pandas 缺失值处理', '识别、填充和验证缺失数据。', 3, 45, 'pandas', 1);
    SELECT array_agg(id ORDER BY id) INTO kp_array
    FROM knowledge_point
    WHERE course_id IN (c_algo, c_python)
      AND name IN ('时间复杂度', 'Dijkstra 最短路径', 'Pandas 缺失值处理');

    INSERT INTO knowledge_mastery (user_id, course_id, section_id, knowledge_point_id, mastery_score, study_seconds, correct_count, wrong_count, review_count, last_source, last_event_at)
    SELECT sid, c_algo, sec_algo_intro, kp_array[1],
           CASE sid WHEN s_zhang THEN 0.88 WHEN s_wang THEN 0.72 ELSE 0.51 END,
           CASE sid WHEN s_zhang THEN 7200 WHEN s_wang THEN 5400 ELSE 2400 END,
           CASE sid WHEN s_zhang THEN 9 WHEN s_wang THEN 7 ELSE 3 END,
           CASE sid WHEN s_zhang THEN 1 WHEN s_wang THEN 3 ELSE 6 END,
           2, 'QUIZ', now() - interval '1 day'
    FROM unnest(ARRAY[s_zhang, s_wang, s_li]) AS sid;
    INSERT INTO knowledge_mastery (user_id, course_id, section_id, knowledge_point_id, mastery_score, study_seconds, correct_count, wrong_count, review_count, last_source, last_event_at)
    SELECT sid, c_python, sec_py_numpy, kp_array[3],
           CASE sid WHEN s_zhao THEN 0.91 WHEN s_sun THEN 0.64 ELSE 0.38 END,
           CASE sid WHEN s_zhao THEN 8100 WHEN s_sun THEN 3900 ELSE 1800 END,
           CASE sid WHEN s_zhao THEN 10 WHEN s_sun THEN 5 ELSE 2 END,
           CASE sid WHEN s_zhao THEN 1 WHEN s_sun THEN 4 ELSE 7 END,
           1, 'ASSIGNMENT', now() - interval '2 days'
    FROM unnest(ARRAY[s_zhao, s_sun, s_he]) AS sid;

    INSERT INTO knowledge_mastery_event (user_id, course_id, section_id, knowledge_point_id, source_type, source_id, delta_score, payload, event_time)
    VALUES
    (s_zhang, c_algo, sec_algo_intro, kp_array[1], 'QUIZ', NULL, 0.08, '{"score":92,"source":"随堂测验"}', now() - interval '1 day'),
    (s_li, c_algo, sec_algo_graph, kp_array[2], 'WRONG_QUESTION', NULL, -0.05, '{"reason":"最短路径条件混淆"}', now() - interval '3 days'),
    (s_zhao, c_python, sec_py_numpy, kp_array[3], 'ASSIGNMENT', NULL, 0.10, '{"score":95,"source":"项目作业"}', now() - interval '2 days'),
    (s_he, c_python, sec_py_numpy, kp_array[3], 'STUDY_SESSION', NULL, 0.03, '{"durationSeconds":900}', now() - interval '5 minutes');

    INSERT INTO learning_path (user_id, course_id, path_type, path_data, total_points, completed_points, ai_reason, ai_confidence, status, started_at, created_at, updated_at)
    VALUES
    (s_zhang, c_algo, 'AI_RECOMMENDED', jsonb_build_object('nodes', jsonb_build_array('时间复杂度', 'Dijkstra 最短路径', '动态规划')), 3, 2, '掌握度较高，建议进入图算法综合训练。', 0.86, 'ACTIVE', now() - interval '12 days', now() - interval '12 days', now() - interval '1 day')
    RETURNING id INTO lp_id;
    INSERT INTO learning_path_progress (path_id, knowledge_point_id, section_id, status, score, time_spent_seconds, completed_at)
    VALUES
    (lp_id, kp_array[1], sec_algo_intro, 'COMPLETED', 92, 3600, now() - interval '6 days'),
    (lp_id, kp_array[2], sec_algo_graph, 'IN_PROGRESS', 68, 1800, NULL);

    INSERT INTO assignment (course_id, class_id, title, description, deadline, created_at)
    VALUES (c_algo, cls_algo, '算法复杂度分析作业', '提交三段代码的复杂度分析，并说明递归式推导过程。', now() + interval '5 days', now() - interval '15 days')
    RETURNING id INTO assign_algo;
    INSERT INTO assignment (course_id, class_id, title, description, deadline, created_at)
    VALUES (c_python, cls_python, '数据清洗实践报告', '基于给定 CSV 数据完成缺失值、异常值和可视化分析。', now() + interval '6 days', now() - interval '14 days')
    RETURNING id INTO assign_python;

    INSERT INTO submission (assignment_id, user_id, content, attachment, score, ai_comment, created_at, graded_at, plagiarism_score, plagiarism_flags, plagiarism_checked_at)
    VALUES (assign_algo, s_zhang, '已完成三种复杂度推导，并补充递归树分析。', '/files/submissions/zhang-wei-complexity.pdf', 92, 'AI 初评：推导完整，建议补充边界条件。', now() - interval '9 days', now() - interval '8 days', 0.08, '{"level":"LOW","matches":[]}', now() - interval '8 days')
    RETURNING id INTO sub_zhang;
    INSERT INTO submission (assignment_id, user_id, content, attachment, score, ai_comment, created_at, graded_at, plagiarism_score, plagiarism_flags, plagiarism_checked_at)
    VALUES (assign_algo, s_wang, '完成主定理分析，但递归边界解释不充分。', '/files/submissions/wang-fang-complexity.pdf', 78, 'AI 初评：主体正确，边界条件略弱。', now() - interval '8 days', now() - interval '7 days', 0.16, '{"level":"MEDIUM","matches":["递归式模板相似"]}', now() - interval '7 days')
    RETURNING id INTO sub_wang;
    INSERT INTO submission (assignment_id, user_id, content, score, ai_comment, created_at, graded_at, plagiarism_score, plagiarism_flags, plagiarism_checked_at) VALUES
    (assign_algo, s_li, '只完成部分题目，图算法复杂度仍需复习。', 55, 'AI 初评：缺少关键推导。', now() - interval '6 days', now() - interval '5 days', 0.05, '{"level":"LOW"}', now() - interval '5 days'),
    (assign_python, s_zhao, '完成数据清洗和图表解释，报告结构完整。', 95, 'AI 初评：分析完整，图表表达清楚。', now() - interval '7 days', now() - interval '6 days', 0.04, '{"level":"LOW"}', now() - interval '6 days'),
    (assign_python, s_sun, '完成缺失值处理，异常值解释不足。', 73, 'AI 初评：需要补充异常值依据。', now() - interval '5 days', now() - interval '4 days', 0.12, '{"level":"MEDIUM"}', now() - interval '4 days'),
    (assign_python, s_he, '尚未提交完整报告，只上传了清洗代码片段。', 42, 'AI 初评：内容不完整。', now() - interval '3 days', now() - interval '2 days', 0.03, '{"level":"LOW"}', now() - interval '2 days');

    INSERT INTO assignment_audit (assignment_id, submission_id, operator_id, action, source, before_score, after_score, before_state, after_state, message, ai_used, created_at)
    VALUES
    (assign_algo, sub_zhang, t_chen, 'GRADE', 'AI_ASSISTED', NULL, 92, NULL, 'GRADED', '采纳 AI 初评并人工确认。', true, now() - interval '8 days'),
    (assign_algo, sub_wang, t_chen, 'ADJUST_SCORE', 'TEACHER', 74, 78, 'AI_GRADED', 'TEACHER_ADJUSTED', '教师补充查看附件后上调分数。', true, now() - interval '7 days');

    INSERT INTO quiz (course_id, class_id, section_id, title, description, duration_minutes, start_at, end_at, status, shuffle_questions, created_by, created_at)
    VALUES (c_algo, cls_algo, sec_algo_intro, '算法基础随堂测验', '覆盖复杂度、递归和基础图概念。', 30, now() - interval '10 days', now() + interval '10 days', 'PUBLISHED', true, t_chen, now() - interval '11 days')
    RETURNING id INTO quiz_algo;
    INSERT INTO quiz_question (quiz_id, type, content, options, answer, score, sort)
    VALUES
    (quiz_algo, 'SINGLE_CHOICE', '二分查找的时间复杂度是多少？', '["O(1)","O(log n)","O(n)","O(n log n)"]', '"O(log n)"', 10, 1)
    RETURNING id INTO q1;
    INSERT INTO quiz_question (quiz_id, type, content, options, answer, score, sort)
    VALUES
    (quiz_algo, 'SHORT_ANSWER', '简述 Dijkstra 算法不能处理负权边的原因。', NULL, '"负权边会破坏已确定最短距离的贪心前提。"', 20, 2)
    RETURNING id INTO q2;
    INSERT INTO quiz (course_id, class_id, section_id, title, description, duration_minutes, start_at, end_at, status, shuffle_questions, created_by, created_at)
    VALUES (c_python, cls_python, sec_py_numpy, 'Python数据处理测验', '检查 Pandas 缺失值与异常值处理。', 25, now() - interval '9 days', now() + interval '11 days', 'PUBLISHED', false, t_liu, now() - interval '10 days')
    RETURNING id INTO quiz_python;
    INSERT INTO quiz_question (quiz_id, type, content, options, answer, score, sort)
    VALUES
    (quiz_python, 'SINGLE_CHOICE', 'Pandas 中查看缺失值数量常用哪个方法？', '["isna().sum()","drop()","merge()","groupby()"]', '"isna().sum()"', 10, 1),
    (quiz_python, 'SHORT_ANSWER', '说明均值填充和中位数填充的适用差异。', NULL, '"中位数对异常值更稳健。"', 20, 2);
    INSERT INTO quiz_attempt (quiz_id, user_id, answers, score, status, started_at, submitted_at) VALUES
    (quiz_algo, s_zhang, jsonb_build_object(q1::text, 'O(log n)', q2::text, '负权边会破坏贪心确定性'), 29, 'SUBMITTED', now() - interval '6 days 1 hour', now() - interval '6 days'),
    (quiz_algo, s_wang, jsonb_build_object(q1::text, 'O(log n)', q2::text, '不确定'), 18, 'SUBMITTED', now() - interval '5 days 1 hour', now() - interval '5 days'),
    (quiz_python, s_zhao, '{"1":"isna().sum()","2":"中位数更稳健"}', 30, 'SUBMITTED', now() - interval '4 days 1 hour', now() - interval '4 days'),
    (quiz_python, s_he, '{"1":"drop()"}', 8, 'SUBMITTED', now() - interval '3 days 1 hour', now() - interval '3 days');

    INSERT INTO wrong_question (user_id, course_id, assignment_id, question_content, correct_answer, user_answer, explanation, mastered, review_count, created_at, last_reviewed_at) VALUES
    (s_wang, c_algo, assign_algo, '递归式 T(n)=2T(n/2)+n 的复杂度是多少？', 'O(n log n)', 'O(n)', '每层总代价为 n，共 log n 层。', false, 2, now() - interval '6 days', now() - interval '2 days'),
    (s_li, c_algo, assign_algo, 'Dijkstra 是否适用于负权图？', '不适用', '适用', '负权边会导致已确定节点距离被再次降低。', false, 3, now() - interval '5 days', now() - interval '1 day'),
    (s_he, c_python, assign_python, '缺失值是否总是应该删除？', '不是，应结合业务和缺失比例选择填充或删除。', '是', '直接删除可能引入样本偏差。', false, 1, now() - interval '3 days', now() - interval '1 day');

    INSERT INTO document (user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count, upload_time)
    VALUES (t_chen, c_algo, cls_algo, 'course', '算法课程讲义.pdf', 'pdf', '/files/demo/algorithm/complexity-notes.pdf', 'demo/algorithm/complexity-notes.pdf', 'READY', 2, now() - interval '30 days')
    RETURNING id INTO doc_id;
    INSERT INTO document_chunk (document_id, chunk_index, page_no, content)
    VALUES (doc_id, 1, 1, '时间复杂度用于描述输入规模增长时算法耗时的变化趋势。')
    RETURNING id INTO doc_chunk_id;
    INSERT INTO document_chunk_embedding (chunk_id, embedding, subject, grade, tags)
    VALUES (doc_chunk_id, '[0.01,0.02,0.03]', '计算机', '本科', '复杂度,算法');
    INSERT INTO document_chunk (document_id, chunk_index, page_no, content)
    VALUES (doc_id, 2, 2, '图算法通常需要结合节点、边和权重理解路径搜索问题。')
    RETURNING id INTO doc_chunk_id;
    INSERT INTO document_chunk_embedding (chunk_id, embedding, subject, grade, tags)
    VALUES (doc_chunk_id, '[0.02,0.03,0.04]', '计算机', '本科', '图算法');

    INSERT INTO knowledge_asset (owner_id, course_id, class_id, section_id, resource_id, asset_kind, title, content_type, source_url, file_path, text_content, visibility, status, chunk_count, created_at, updated_at)
    VALUES (t_chen, c_algo, cls_algo, sec_algo_intro, res_algo_pdf, 'RESOURCE_FILE', '算法课程讲义知识资产', 'pdf', '/files/demo/algorithm/complexity-notes.pdf', 'demo/algorithm/complexity-notes.pdf', '时间复杂度、递归分析和图算法基础。', 'course', 'READY', 2, now() - interval '30 days', now() - interval '30 days')
    RETURNING id INTO asset_id;
    INSERT INTO qa_chunk (source, owner_id, course_id, class_id, visibility, content, embedding, meta, created_at, updated_at)
    VALUES
    ('asset:' || asset_id, t_chen, c_algo, cls_algo, 'course', '时间复杂度用于描述输入规模增长时算法耗时的变化趋势。', array_fill(0.01::real, ARRAY[1536])::vector, jsonb_build_object('dataset','realistic_usage_accounts','assetId',asset_id,'resourceId',res_algo_pdf,'chunkIndex',1), now() - interval '30 days', now() - interval '30 days'),
    ('asset:' || asset_id, t_chen, c_algo, cls_algo, 'course', '图算法通常需要结合节点、边和权重理解路径搜索问题。', array_fill(0.02::real, ARRAY[1536])::vector, jsonb_build_object('dataset','realistic_usage_accounts','assetId',asset_id,'resourceId',res_algo_pdf,'chunkIndex',2), now() - interval '30 days', now() - interval '30 days');

    INSERT INTO podcast (user_id, course_id, section_id, title, script, audio_url, status, duration_seconds, review_comment, reviewed_at, created_at, updated_at)
    VALUES (t_chen, c_algo, sec_algo_graph, '算法课程课前导学播客', '本期导学介绍最短路径问题、Dijkstra 算法的适用条件和常见误区。', '/files/podcast/algorithm-guide.mp3', 'READY', 420, '内容准确，可发布给学生预习。', now() - interval '20 days', now() - interval '21 days', now() - interval '20 days')
    RETURNING id INTO podcast_id;
    INSERT INTO knowledge_asset (owner_id, course_id, class_id, section_id, podcast_id, asset_kind, title, content_type, source_url, text_content, visibility, status, chunk_count)
    VALUES (t_chen, c_algo, cls_algo, sec_algo_graph, podcast_id, 'PODCAST_SCRIPT', '算法课程课前导学播客脚本', 'text/plain', 'podcast:' || podcast_id, '本期导学介绍最短路径问题、Dijkstra 算法的适用条件和常见误区。', 'course', 'READY', 1)
    RETURNING id INTO asset_id;
    INSERT INTO qa_chunk (source, owner_id, course_id, class_id, visibility, content, embedding, meta)
    VALUES ('asset:' || asset_id, t_chen, c_algo, cls_algo, 'course', '本期导学介绍最短路径问题、Dijkstra 算法的适用条件和常见误区。', array_fill(0.03::real, ARRAY[1536])::vector, jsonb_build_object('dataset','realistic_usage_accounts','assetId',asset_id,'podcastId',podcast_id,'chunkIndex',1));

    INSERT INTO knowledge_entity (course_id, section_id, resource_id, name, type, description, importance, embedding, embedding_vector)
    VALUES (c_algo, sec_algo_intro, res_algo_pdf, '时间复杂度', 'CONCEPT', '算法效率分析的核心概念。', 5, '[0.1,0.2]', array_fill(0.04::real, ARRAY[1536])::vector)
    RETURNING id INTO entity_algo;
    INSERT INTO knowledge_entity (course_id, section_id, resource_id, name, type, description, importance, embedding, embedding_vector)
    VALUES (c_algo, sec_algo_graph, res_algo_video, 'Dijkstra 算法', 'ALGORITHM', '非负权图上的单源最短路径算法。', 5, '[0.2,0.3]', array_fill(0.05::real, ARRAY[1536])::vector)
    RETURNING id INTO entity_graph;
    INSERT INTO knowledge_relation (source_id, target_id, relation_type, strength)
    VALUES (entity_algo, entity_graph, 'PREREQUISITE', 0.76);

    INSERT INTO ai_assistant_session (user_id, course_id, title, created_at, updated_at)
    VALUES (s_zhang, c_algo, '图算法答疑', now() - interval '4 days', now() - interval '4 days')
    RETURNING id INTO assistant_session_id;
    INSERT INTO ai_assistant_message (session_id, role, content, evidence, created_at) VALUES
    (assistant_session_id, 'USER', '为什么 Dijkstra 不能处理负权边？', '[]', now() - interval '4 days 5 minutes'),
    (assistant_session_id, 'ASSISTANT', '因为负权边会破坏已经确定最短距离的贪心前提，需要改用 Bellman-Ford 等算法。', jsonb_build_array(jsonb_build_object('source','qa_chunk','courseId',c_algo,'assetTitle','算法课程讲义知识资产','chunk','图算法通常需要结合节点、边和权重理解路径搜索问题。')), now() - interval '4 days');

    INSERT INTO ai_rerank_metric (teacher_id, scene, status, candidate_count, returned_count, adopted, created_at) VALUES
    (t_chen, 'RESOURCE_RECOMMENDATION', 'SUCCESS', 8, 4, true, now() - interval '3 days'),
    (t_liu, 'LEARNING_PATH', 'SUCCESS', 6, 3, true, now() - interval '2 days');
    INSERT INTO innovation_metric_event (teacher_id, user_id, course_id, feature_key, event_type, created_at) VALUES
    (t_chen, s_zhang, c_algo, 'assistant_evidence', 'USED', now() - interval '4 days'),
    (t_chen, s_wang, c_algo, 'knowledge_mastery', 'UPDATED', now() - interval '3 days'),
    (t_chen, s_li, c_algo, 'teacher_intervention_copilot', 'VIEWED', now() - interval '2 days'),
    (t_liu, s_zhao, c_python, 'ai_quiz_generation', 'USED', now() - interval '2 days'),
    (t_liu, s_he, c_python, 'innovation_evaluation', 'VIEWED', now() - interval '1 day');

    INSERT INTO notification (user_id, type, title, content, link, is_read, created_at, read_at) VALUES
    (s_li, 'RISK_ALERT', '学习进度提醒', '你在图算法章节的完成率偏低，请优先完成导学任务。', '/learning-path', false, now() - interval '1 day', NULL),
    (s_he, 'ASSIGNMENT', '作业反馈已更新', '数据清洗实践报告已完成 AI 初评和教师批注。', '/assignments', true, now() - interval '2 days', now() - interval '1 day'),
    (t_chen, 'TEACHER_COPILOT', '班级干预建议已生成', '系统识别到 1 名图算法风险学生。', '/teach/analytics', false, now() - interval '1 day', NULL);
    INSERT INTO notice (title, content, created_by, priority, created_at)
    VALUES ('本周算法答疑安排', '周三晚安排图算法专题答疑，请提前提交问题。', t_chen, 'HIGH', now() - interval '3 days');
    INSERT INTO direct_message (sender_id, receiver_id, content, is_read, created_at) VALUES
    (s_li, t_chen, '老师，我对 Dijkstra 的松弛过程还是不太理解。', true, now() - interval '2 days'),
    (t_chen, s_li, '先看字幕里的负权边反例，再完成错题复习。', false, now() - interval '1 day'),
    (t_liu, s_he, '你的报告还缺少异常值处理说明，今天补充后我再复核。', false, now() - interval '1 day');

    INSERT INTO comment (course_id, user_id, content, chapter_id, likes, created_at)
    VALUES (c_algo, s_wang, '递归树分析那一节很有帮助，建议再补一个主定理对比例子。', sec_algo_intro, 2, now() - interval '6 days')
    RETURNING id INTO doc_chunk_id;
    INSERT INTO comment_like (comment_id, user_id, created_at) VALUES
    (doc_chunk_id, s_zhang, now() - interval '5 days'),
    (doc_chunk_id, s_li, now() - interval '5 days');

    INSERT INTO achievement (code, name, description, icon, category, threshold, rarity, points)
    VALUES
    ('FOCUSED_LEARNER', '专注学习者', '累计学习时长达到阶段目标。', 'Flame', 'study', 1, 'rare', 30)
    ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name
    RETURNING id INTO ach_focus;
    INSERT INTO achievement (code, name, description, icon, category, threshold, rarity, points)
    VALUES
    ('AI_EXPLORER', 'AI 探索者', '完成一次带证据链的 AI 助手学习。', 'Sparkles', 'ai', 1, 'common', 20)
    ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name
    RETURNING id INTO ach_ai;
    INSERT INTO user_achievement (user_id, achievement_id, progress, unlocked, unlocked_at) VALUES
    (s_zhang, ach_focus, 100, true, now() - interval '5 days'),
    (s_zhang, ach_ai, 100, true, now() - interval '4 days'),
    (s_wang, ach_focus, 80, false, NULL),
    (s_zhao, ach_ai, 100, true, now() - interval '3 days');

    INSERT INTO user_profile (user_id, total_study_seconds, completed_courses, weekly_study_seconds, monthly_study_seconds, active_days_7d, active_days_30d, completion_rate, consistency_score, streak_days, last_active_at, ai_session_count, ai_session_ratio, top_course_tags, preferred_difficulty, learning_motivation, learning_style, recent_stats, interests, weak_topics, risk_flags) VALUES
    (s_zhang, 28800, 1, 7200, 24000, 5, 18, 0.86, 0.82, 6, now() - interval '1 day', 5, 0.32, '算法,图结构', '中等偏难', '希望提升算法竞赛能力', '案例驱动', '{"quizAvg":92,"assignmentAvg":92}', '图算法,动态规划', '动态规划状态设计', '[]'),
    (s_wang, 21600, 0, 5400, 18000, 4, 15, 0.71, 0.68, 3, now() - interval '2 days', 3, 0.24, '算法,递归', '中等', '准备期末考试', '讲解+练习', '{"quizAvg":78,"assignmentAvg":78}', '复杂度分析', '递归边界', '["needs_review"]'),
    (s_li, 9600, 0, 1800, 7200, 2, 9, 0.43, 0.35, 1, now() - interval '5 days', 2, 0.18, '图算法', '基础', '补齐薄弱章节', '短视频+错题', '{"quizAvg":55,"assignmentAvg":55}', '路径搜索', 'Dijkstra 条件', '["inactive","low_mastery"]'),
    (s_zhao, 31200, 1, 8100, 26000, 6, 20, 0.90, 0.88, 7, now() - interval '1 day', 4, 0.28, 'Python,Pandas', '中等', '完成数据分析项目', '项目实践', '{"quizAvg":95,"assignmentAvg":95}', '数据清洗,可视化', '统计解释', '[]'),
    (s_sun, 16800, 0, 3900, 14000, 3, 13, 0.62, 0.57, 2, now() - interval '3 days', 2, 0.21, 'Python', '中等', '提升报告表达', '任务清单', '{"quizAvg":73,"assignmentAvg":73}', 'Pandas', '异常值解释', '["needs_feedback"]'),
    (s_he, 7200, 0, 900, 5200, 1, 6, 0.29, 0.24, 0, now() - interval '9 days', 1, 0.12, 'Python,数据清洗', '基础', '补交项目报告', '一步一步指导', '{"quizAvg":42,"assignmentAvg":42}', '数据清洗', '缺失值处理', '["inactive","assignment_risk"]');

    INSERT INTO teacher_profile (user_id, total_classes, total_learners, avg_grading_delay_hours, active_classrooms_30d, ai_review_sessions, response_median_minutes, satisfaction_score, last_active_at, teaching_style, focus_tags, assistant_usage, preferences, highlights, alerts, ai_grading_ratio, active_class_rank) VALUES
    (t_chen, 1, 3, 18.5, 1, 12, 42, 4.7, now() - interval '3 hours', '结构化推导', '算法,图结构,错题复盘', '高频使用证据链助手和 AI 批改', '{"notify":"risk_first"}', '张伟掌握度提升明显', '李明图算法风险偏高', 0.82, 'A'),
    (t_liu, 1, 3, 14.2, 1, 9, 36, 4.8, now() - interval '2 hours', '项目驱动', 'Python,Pandas,项目报告', '高频使用题目生成和效果评估', '{"notify":"assignment_first"}', '赵敏项目报告完成度高', '何强作业补交风险偏高', 0.76, 'A');

    INSERT INTO class_activity_log (class_id, course_id, user_id, activity_type, title, summary, payload, importance, occurred_at) VALUES
    (cls_algo, c_algo, s_zhang, 'QUIZ_SUBMITTED', '张伟完成算法测验', '得分 29/30，复杂度掌握稳定。', '{"score":29}', 2, now() - interval '6 days'),
    (cls_algo, c_algo, s_li, 'RISK_DETECTED', '李明触发图算法预警', '学习进度和错题数量均低于班级均值。', '{"risk":"low_mastery"}', 5, now() - interval '1 day'),
    (cls_python, c_python, s_he, 'ASSIGNMENT_RISK', '何强报告不完整', '数据清洗报告缺少异常值说明。', '{"risk":"incomplete_submission"}', 4, now() - interval '2 days');

    INSERT INTO peer_review_task (assignment_id, peer_count, rubric, max_score, status, created_by, created_at)
    VALUES (assign_algo, 2, '关注复杂度推导、边界条件和表达清晰度。', 100, 'OPEN', t_chen, now() - interval '7 days')
    RETURNING id INTO pr_task;
    INSERT INTO peer_review_assignment (task_id, reviewer_id, submission_id) VALUES
    (pr_task, s_wang, sub_zhang),
    (pr_task, s_zhang, sub_wang);
    INSERT INTO peer_review_result (task_id, reviewer_id, submission_id, score, comment, submitted_at) VALUES
    (pr_task, s_wang, sub_zhang, 90, '推导过程清楚，建议补充更多代码注释。', now() - interval '4 days'),
    (pr_task, s_zhang, sub_wang, 78, '主定理使用正确，但递归边界还可以更明确。', now() - interval '4 days');
END $$;

COMMIT;
