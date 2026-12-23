package com.example.learning.modules.learn;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.learn.service.StudySessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.assertThat;

@Transactional
class StudySessionServiceTest extends AbstractIntegrationTest {
    private static final long USER_ONE_ID = 9101L;
    private static final long USER_TWO_ID = 9102L;
    private static final long USER_THREE_ID = 9103L;
    private static final long COURSE_ONE_ID = 9201L;
    private static final long COURSE_TWO_ID = 9202L;
    private static final long COURSE_THREE_ID = 9203L;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StudySessionService studySessionService;

    @Autowired
    private StudySessionMapper studySessionMapper;

    @BeforeEach
    void prepareFixtureGraph() {
        upsertUser(USER_ONE_ID, "study-session-user-one");
        upsertUser(USER_TWO_ID, "study-session-user-two");
        upsertUser(USER_THREE_ID, "study-session-user-three");
        upsertCourse(COURSE_ONE_ID, "Study Session Course One");
        upsertCourse(COURSE_TWO_ID, "Study Session Course Two");
        upsertCourse(COURSE_THREE_ID, "Study Session Course Three");
        for (long[] enrollment : new long[][]{
            {USER_ONE_ID, COURSE_ONE_ID}, {USER_TWO_ID, COURSE_TWO_ID}, {USER_THREE_ID, COURSE_THREE_ID}}) {
            jdbcTemplate.update("INSERT INTO enroll (user_id, course_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                enrollment[0], enrollment[1]);
        }
        studySessionMapper.delete(new LambdaQueryWrapper<StudySession>()
            .in(StudySession::getUserId, USER_ONE_ID, USER_TWO_ID, USER_THREE_ID));
    }

    private void upsertUser(long userId, String username) {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, role, nickname, created_at)
            VALUES (?, ?, 'STUDENT', ?, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, username = EXCLUDED.username, nickname = EXCLUDED.nickname
            """, userId, username, username);
    }

    private void upsertCourse(long courseId, String title) {
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, status, view_count, enroll_count, created_at)
            VALUES (?, ?, 'Integration test course', 1, 0, 0, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, status = EXCLUDED.status
            """, courseId, title);
    }

    @Test
    void startSessionClosesPreviousActiveSessions() {
        StudySession first = studySessionService.startSession(USER_ONE_ID, COURSE_ONE_ID, null, null, "course", null);
        // Seed persisted server state; client timestamps are deliberately no longer a test clock.
        first.setStartAt(LocalDateTime.now().minusSeconds(60));
        first.setEndAt(first.getStartAt());
        studySessionMapper.updateById(first);
        StudySession second = studySessionService.startSession(USER_ONE_ID, COURSE_ONE_ID, null, null, "course", null);

        StudySession reloadedFirst = studySessionMapper.selectById(first.getId());
        assertThat(reloadedFirst.getStatus()).isEqualTo(StudySessionStatus.TIMEOUT);
        assertThat(reloadedFirst.getDurationSeconds()).isPositive();

        StudySession reloadedSecond = studySessionMapper.selectById(second.getId());
        assertThat(reloadedSecond.getStatus()).isEqualTo(StudySessionStatus.ACTIVE);
    }

    @Test
    void finishSessionClampsToMaximumDuration() {
        StudySession session = studySessionService.startSession(USER_TWO_ID, COURSE_TWO_ID, null, null, "course", null);
        session.setStartAt(LocalDateTime.now().minusHours(4));
        session.setEndAt(LocalDateTime.now().minusSeconds(30).withNano(0));
        session.setDurationSeconds(4 * 3600 - 10);
        studySessionMapper.updateById(session);
        LocalDateTime lastHeartbeat = session.getEndAt();
        StudySession finished = studySessionService.finishSession(USER_TWO_ID, session.getId(), LocalDateTime.now(), StudySessionStatus.COMPLETED);

        assertThat(finished.getDurationSeconds()).isEqualTo(4 * 3600);
        assertThat(finished.getEndAt()).isEqualTo(lastHeartbeat.plusSeconds(10));
        assertThat(finished.getStatus()).isEqualTo(StudySessionStatus.TIMEOUT);
    }

    @Test
    void timeoutSessionsUpdatesDurationAndStatus() {
        studySessionMapper.delete(new LambdaQueryWrapper<StudySession>()
            .eq(StudySession::getUserId, USER_THREE_ID)
            .eq(StudySession::getStatus, StudySessionStatus.ACTIVE));
        StudySession created = studySessionService.startSession(USER_THREE_ID, COURSE_THREE_ID, null, null, "course", null);
        created.setStartAt(LocalDateTime.now().minusMinutes(50));
        created.setEndAt(created.getStartAt().plusSeconds(60));
        created.setDurationSeconds(60);
        studySessionMapper.updateById(created);

        int updated = studySessionService.timeoutSessions(LocalDateTime.now().minusMinutes(5));
        assertThat(updated).isEqualTo(1);

        StudySession timedOut = studySessionMapper.selectById(created.getId());
        assertThat(timedOut).isNotNull();
        assertThat(timedOut.getStatus()).isEqualTo(StudySessionStatus.TIMEOUT);
        assertThat(timedOut.getDurationSeconds()).isEqualTo(60);
    }

    @Test
    void statisticsUseRecordedSecondsWithoutGrowingDisconnectedOrZeroSessions() {
        StudySession session = studySessionService.startSession(USER_ONE_ID, COURSE_ONE_ID, null, null, "course", null);
        session.setStartAt(LocalDateTime.now().minusDays(1));
        session.setEndAt(session.getStartAt());
        studySessionMapper.updateById(session);
        assertThat(studySessionMapper.sumTotalDurationForUser(USER_ONE_ID)).isZero();
        assertThat(studySessionMapper.countActiveDaysForUserBetween(USER_ONE_ID,
            LocalDateTime.now().minusDays(2), LocalDateTime.now().plusDays(1))).isZero();
        session.setDurationSeconds(60);
        studySessionMapper.updateById(session);
        assertThat(studySessionMapper.sumTotalDurationForUser(USER_ONE_ID)).isEqualTo(60);
        assertThat(studySessionMapper.sumHoursForUser(USER_ONE_ID, COURSE_ONE_ID)).isEqualTo(1d / 60d);
        session.setStatus(StudySessionStatus.CANCELLED);
        studySessionMapper.updateById(session);
        assertThat(studySessionMapper.sumHoursForUser(USER_ONE_ID, COURSE_ONE_ID)).isZero();
    }
}
