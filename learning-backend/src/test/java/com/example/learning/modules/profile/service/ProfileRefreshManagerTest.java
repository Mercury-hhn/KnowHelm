package com.example.learning.modules.profile.service;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.service.StudySessionService;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.service.AssignmentAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@Import(ProfileRefreshManagerTest.ListenerConfig.class)
@Transactional
class ProfileRefreshManagerTest extends AbstractIntegrationTest {

    private static final long STUDENT_ID = 98_720L;
    private static final long TEACHER_ID = 98_721L;
    private static final long COURSE_ID = 98_722L;
    private static final long ASSIGNMENT_ID = 98_723L;
    private static final long SUBMISSION_ID = 98_724L;

    @Autowired
    private ProfileRefreshManager profileRefreshManager;

    @Autowired
    private StudySessionService studySessionService;

    @Autowired
    private AssignmentAuditService assignmentAuditService;

    @Autowired
    private TestProfileRefreshListener testRefreshListener;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        testRefreshListener.clear();
        jdbcTemplate.update("""
            INSERT INTO users (id, username, role, created_at)
            VALUES
                (?, 'profile-refresh-student', 'STUDENT', now()),
                (?, 'profile-refresh-teacher', 'TEACHER', now())
            """, STUDENT_ID, TEACHER_ID);
        jdbcTemplate.update("""
            INSERT INTO course (id, title, teacher_id, status, created_at)
            VALUES (?, 'Profile refresh course', ?, 1, now())
            """, COURSE_ID, TEACHER_ID);
        jdbcTemplate.update("""
            INSERT INTO enroll (user_id, course_id, created_at)
            VALUES (?, ?, now())
            ON CONFLICT (user_id, course_id) DO NOTHING
            """, STUDENT_ID, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO assignment (id, course_id, title, created_at)
            VALUES (?, ?, 'Profile refresh assignment', now())
            """, ASSIGNMENT_ID, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO submission (id, assignment_id, user_id, content, created_at)
            VALUES (?, ?, ?, 'Profile refresh submission', now())
            """, SUBMISSION_ID, ASSIGNMENT_ID, STUDENT_ID);
    }

    @Test
    void flushPendingProcessesUserEventsFromStudySessions() {
        var startAt = LocalDateTime.now().minusMinutes(20);
        var session = studySessionService.startSession(STUDENT_ID, COURSE_ID, null, null, "test", startAt);
        studySessionService.finishSession(STUDENT_ID, session.getId(), LocalDateTime.now(), StudySessionStatus.COMPLETED);

        profileRefreshManager.flushPending();

        assertThat(testRefreshListener.userIds)
            .contains(STUDENT_ID);
    }

    @Test
    void flushPendingProcessesTeacherEventsFromAssignmentAudit() {
        AssignmentAudit audit = new AssignmentAudit();
        audit.setAssignmentId(ASSIGNMENT_ID);
        audit.setSubmissionId(SUBMISSION_ID);
        audit.setOperatorId(TEACHER_ID);
        audit.setAction("GRADE_MANUAL");
        audit.setAiUsed(false);
        audit.setCreatedAt(LocalDateTime.now());

        assignmentAuditService.record(audit);
        profileRefreshManager.flushPending();

        assertThat(testRefreshListener.teacherIds)
            .contains(TEACHER_ID);
        assertThat(testRefreshListener.userIds)
            .contains(TEACHER_ID);
    }

    @TestConfiguration
    static class ListenerConfig {
        @Bean
        TestProfileRefreshListener testProfileRefreshListener() {
            return new TestProfileRefreshListener();
        }
    }

    static class TestProfileRefreshListener implements ProfileRefreshListener {

        final List<Long> userIds = new CopyOnWriteArrayList<>();
        final List<Long> teacherIds = new CopyOnWriteArrayList<>();

        @Override
        public void onUserProfileRefreshed(Long userId) {
            if (userId != null) {
                userIds.add(userId);
            }
        }

        @Override
        public void onTeacherProfileRefreshed(Long teacherId) {
            if (teacherId != null) {
                teacherIds.add(teacherId);
            }
        }

        void clear() {
            userIds.clear();
            teacherIds.clear();
        }
    }
}
