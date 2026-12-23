BEGIN;

DO $$
DECLARE
    t_liu bigint;
    c_algo bigint;
    c_python bigint;
    c_edtech bigint;
    sec_algo_intro bigint;
    sec_algo_graph bigint;
    sec_python_pandas bigint;
    sec_edtech_mooc bigint;
BEGIN
    SELECT id INTO t_liu FROM users WHERE username = 'liu_yan' LIMIT 1;
    IF t_liu IS NULL THEN
        RAISE EXCEPTION 'Required teacher user liu_yan not found. Run seed_realistic_usage_accounts.sql first.';
    END IF;

    SELECT c.id INTO c_algo
    FROM course c
    JOIN users u ON u.id = c.teacher_id
    WHERE u.username = 'chen_hao'
      AND c.title = '数据结构与算法进阶'
    ORDER BY c.id DESC
    LIMIT 1;

    SELECT c.id INTO c_python
    FROM course c
    JOIN users u ON u.id = c.teacher_id
    WHERE u.username = 'liu_yan'
      AND c.title = 'Python数据分析实践'
    ORDER BY c.id DESC
    LIMIT 1;

    IF c_algo IS NULL OR c_python IS NULL THEN
        RAISE EXCEPTION 'Required seeded courses not found. Run seed_realistic_usage_accounts.sql first.';
    END IF;

    SELECT id INTO c_edtech FROM course WHERE title = '学习媒体与在线教育技术' ORDER BY id DESC LIMIT 1;
    IF c_edtech IS NULL THEN
        INSERT INTO course(title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at)
        VALUES (
            '学习媒体与在线教育技术',
            '基于 MIT OpenCourseWare CMS.595 的公开课程资源，覆盖 MOOC、在线学习平台与教育技术设计。',
            'https://images.unsplash.com/photo-1516321318423-f06f85e504b3?auto=format&fit=crop&w=1200&q=80',
            '教育技术,在线学习,MOOC,公开课',
            t_liu,
            1,
            328,
            0,
            now() - interval '18 days'
        )
        RETURNING id INTO c_edtech;
    END IF;

    SELECT id INTO sec_algo_intro FROM section WHERE course_id = c_algo ORDER BY sort ASC, id ASC LIMIT 1;
    SELECT id INTO sec_algo_graph FROM section WHERE course_id = c_algo ORDER BY sort DESC, id DESC LIMIT 1;
    SELECT id INTO sec_python_pandas FROM section WHERE course_id = c_python ORDER BY sort ASC, id ASC LIMIT 1;

    SELECT id INTO sec_edtech_mooc
    FROM section
    WHERE course_id = c_edtech AND title = 'MOOC 与在线学习平台'
    ORDER BY id DESC
    LIMIT 1;
    IF sec_edtech_mooc IS NULL THEN
        INSERT INTO section(course_id, title, sort, created_at)
        VALUES (c_edtech, 'MOOC 与在线学习平台', 1, now() - interval '17 days')
        RETURNING id INTO sec_edtech_mooc;
    END IF;

    DELETE FROM resource
    WHERE url IN (
        '/files/open-course/mit-6.006-fall-2011-lecture-16-dijkstra.mp4',
        '/files/open-course/mit-6.006-fall-2011-lecture-16-dijkstra.pdf',
        '/files/open-course/mit-cms.595-spring-2024-session-9-moocs.pptx',
        '/files/open-course/scipy-2017-pandas-tutorial-repository.zip',
        'https://datacarpentry.github.io/python-ecology-lesson/aio.html',
        'https://pyvideo.org/scipy-2017/pandas-for-data-analysis.html'
    );

    INSERT INTO resource(course_id, section_id, type, url, size, created_at)
    VALUES
        (c_algo, sec_algo_graph, 'mp4',
         '/files/open-course/mit-6.006-fall-2011-lecture-16-dijkstra.mp4',
         116970141, now() - interval '15 days'),
        (c_algo, sec_algo_graph, 'pdf',
         '/files/open-course/mit-6.006-fall-2011-lecture-16-dijkstra.pdf',
         806620, now() - interval '15 days'),
        (c_edtech, sec_edtech_mooc, 'pptx',
         '/files/open-course/mit-cms.595-spring-2024-session-9-moocs.pptx',
         18295608, now() - interval '14 days'),
        (c_python, sec_python_pandas, 'zip',
         '/files/open-course/scipy-2017-pandas-tutorial-repository.zip',
         278495, now() - interval '13 days'),
        (c_python, sec_python_pandas, 'html',
         'https://datacarpentry.github.io/python-ecology-lesson/aio.html',
         0, now() - interval '12 days'),
        (c_python, sec_python_pandas, 'html',
         'https://pyvideo.org/scipy-2017/pandas-for-data-analysis.html',
         0, now() - interval '11 days');

    INSERT INTO enroll(user_id, course_id, created_at)
    SELECT u.id, c_edtech, now() - interval '10 days'
    FROM users u
    WHERE u.username IN ('zhang_wei', 'wang_fang', 'li_ming', 'zhao_min', 'sun_yu', 'he_qiang')
    ON CONFLICT (user_id, course_id) DO NOTHING;

    UPDATE course
    SET enroll_count = (SELECT COUNT(*) FROM enroll WHERE course_id = c_edtech)
    WHERE id = c_edtech;
END $$;

COMMIT;
