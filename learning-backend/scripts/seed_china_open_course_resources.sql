BEGIN;

DO $$
DECLARE
    t_chen bigint;
    t_liu bigint;
    c_graphics bigint;
    c_d2l bigint;
    c_os bigint;
    sec_graphics bigint;
    sec_d2l bigint;
    sec_os bigint;
BEGIN
    SELECT id INTO t_chen FROM users WHERE username = 'chen_hao' LIMIT 1;
    SELECT id INTO t_liu FROM users WHERE username = 'liu_yan' LIMIT 1;
    IF t_chen IS NULL OR t_liu IS NULL THEN
        RAISE EXCEPTION 'Required teacher users chen_hao / liu_yan not found.';
    END IF;

    SELECT id INTO c_graphics FROM course WHERE title = '现代计算机图形学入门（GAMES101）' ORDER BY id DESC LIMIT 1;
    IF c_graphics IS NULL THEN
        INSERT INTO course(title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at)
        VALUES (
            '现代计算机图形学入门（GAMES101）',
            '基于 GAMES101 公开课程资料，覆盖光栅化、几何、光线追踪、材质与渲染管线。',
            'https://images.unsplash.com/photo-1558494949-ef010cbdcc31?auto=format&fit=crop&w=1200&q=80',
            '计算机图形学,渲染,公开课,中文课程',
            t_chen,
            1,
            512,
            0,
            now() - interval '9 days'
        )
        RETURNING id INTO c_graphics;
    END IF;

    SELECT id INTO c_d2l FROM course WHERE title = '动手学深度学习（中文）' ORDER BY id DESC LIMIT 1;
    IF c_d2l IS NULL THEN
        INSERT INTO course(title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at)
        VALUES (
            '动手学深度学习（中文）',
            '基于《动手学深度学习》中文公开教材，覆盖神经网络基础、卷积网络、循环网络与现代深度学习实践。',
            'https://images.unsplash.com/photo-1555949963-aa79dcee981c?auto=format&fit=crop&w=1200&q=80',
            '深度学习,机器学习,PyTorch,中文教材',
            t_liu,
            1,
            486,
            0,
            now() - interval '8 days'
        )
        RETURNING id INTO c_d2l;
    END IF;

    SELECT id INTO c_os FROM course WHERE title = '操作系统与 Rust 实践（LearningOS/rCore）' ORDER BY id DESC LIMIT 1;
    IF c_os IS NULL THEN
        INSERT INTO course(title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at)
        VALUES (
            '操作系统与 Rust 实践（LearningOS/rCore）',
            '基于 LearningOS 与 rCore Tutorial 公开资料，覆盖操作系统结构、系统调用、地址空间、进程与 Rust OS 实践。',
            'https://images.unsplash.com/photo-1515879218367-8466d910aaa4?auto=format&fit=crop&w=1200&q=80',
            '操作系统,Rust,rCore,LearningOS,中文课程',
            t_chen,
            1,
            364,
            0,
            now() - interval '7 days'
        )
        RETURNING id INTO c_os;
    END IF;

    SELECT id INTO sec_graphics FROM section WHERE course_id = c_graphics AND title = 'GAMES101 全套公开课件' LIMIT 1;
    IF sec_graphics IS NULL THEN
        INSERT INTO section(course_id, title, sort, created_at)
        VALUES (c_graphics, 'GAMES101 全套公开课件', 1, now() - interval '9 days')
        RETURNING id INTO sec_graphics;
    END IF;

    SELECT id INTO sec_d2l FROM section WHERE course_id = c_d2l AND title = '中文教材与源码资料' LIMIT 1;
    IF sec_d2l IS NULL THEN
        INSERT INTO section(course_id, title, sort, created_at)
        VALUES (c_d2l, '中文教材与源码资料', 1, now() - interval '8 days')
        RETURNING id INTO sec_d2l;
    END IF;

    SELECT id INTO sec_os FROM section WHERE course_id = c_os AND title = 'LearningOS 与 rCore 教程资料' LIMIT 1;
    IF sec_os IS NULL THEN
        INSERT INTO section(course_id, title, sort, created_at)
        VALUES (c_os, 'LearningOS 与 rCore 教程资料', 1, now() - interval '7 days')
        RETURNING id INTO sec_os;
    END IF;

    DELETE FROM resource
    WHERE url LIKE '/files/open-course-cn/%';

    INSERT INTO resource(course_id, section_id, type, url, size, created_at)
    VALUES
        (c_graphics, sec_graphics, 'html', '/files/open-course-cn/games101/games101-course-page.html', 24228, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_01.pdf', 55531380, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_02.pdf', 12873787, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_03.pdf', 6321623, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_04.pdf', 4953517, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_04_supp.pdf', 676739, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_05.pdf', 7577315, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_06.pdf', 11262962, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_07.pdf', 13083825, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_08.pdf', 44644292, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_09.pdf', 30418283, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_10.pdf', 37344805, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_11.pdf', 21402978, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_12.pdf', 30696370, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_13.pdf', 16517845, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_14.pdf', 9860775, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_15.pdf', 23774513, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_16.pdf', 13133483, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_17.pdf', 37085328, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_18.pdf', 101020814, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_19.pdf', 10444928, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_20.pdf', 15961672, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_21.pdf', 29756865, now() - interval '9 days'),
        (c_graphics, sec_graphics, 'pdf', '/files/open-course-cn/games101/GAMES101_Lecture_22.pdf', 15874427, now() - interval '9 days'),
        (c_d2l, sec_d2l, 'pdf', '/files/open-course-cn/d2l-zh-book.pdf', 32671481, now() - interval '8 days'),
        (c_d2l, sec_d2l, 'zip', '/files/open-course-cn/d2l-zh-master.zip', 127469209, now() - interval '8 days'),
        (c_os, sec_os, 'zip', '/files/open-course-cn/learningos-os-lectures-master.zip', 107133857, now() - interval '7 days'),
        (c_os, sec_os, 'zip', '/files/open-course-cn/rcore-tutorial-book-v3-main.zip', 26806671, now() - interval '7 days');

    INSERT INTO enroll(user_id, course_id, created_at)
    SELECT u.id, course_id, now() - interval '6 days'
    FROM users u
    CROSS JOIN (VALUES (c_graphics), (c_d2l), (c_os)) AS target(course_id)
    WHERE u.username IN ('zhang_wei', 'wang_fang', 'li_ming', 'zhao_min', 'sun_yu', 'he_qiang')
    ON CONFLICT (user_id, course_id) DO NOTHING;

    UPDATE course c
    SET enroll_count = sub.count
    FROM (
        SELECT course_id, COUNT(*) AS count
        FROM enroll
        WHERE course_id IN (c_graphics, c_d2l, c_os)
        GROUP BY course_id
    ) sub
    WHERE c.id = sub.course_id;
END $$;

COMMIT;
