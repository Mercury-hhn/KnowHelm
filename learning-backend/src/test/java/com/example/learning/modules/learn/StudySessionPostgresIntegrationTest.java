package com.example.learning.modules.learn;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.learn.service.StudySessionService;
import com.example.learning.modules.stats.model.DailyDuration;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real PostgreSQL coverage for server-credited study-session time.
 *
 * <p>The service proxy, transaction interceptor, MyBatis mapper, and PostgreSQL
 * schema are used directly. Fixtures are isolated from demo/bootstrap data.</p>
 */
class StudySessionPostgresIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime CROSS_DAY_START = LocalDateTime.of(2026, 1, 1, 23, 59, 30);
    private static final LocalDateTime NEXT_DAY_AFTER_PAUSE = LocalDateTime.of(2026, 1, 2, 0, 0, 30);
    private static final LocalDateTime NEXT_DAY_RESUME = LocalDateTime.of(2026, 1, 2, 0, 1);
    private static final LocalDateTime NEXT_DAY_FINISH = LocalDateTime.of(2026, 1, 2, 0, 2);

    @Autowired
    private StudySessionService studySessionService;

    @Autowired
    private StudySessionMapper studySessionMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenService tokenService;

    private Fixture fixture;
    private AtomicReference<Instant> currentTime;
    private Object serviceTarget;
    private Clock originalClock;

    @BeforeEach
    void createFixtureAndControlledClock() {
        serviceTarget = AopTestUtils.getTargetObject(studySessionService);
        originalClock = (Clock) ReflectionTestUtils.getField(serviceTarget, "clock");
        currentTime = new AtomicReference<>(CROSS_DAY_START.atZone(ZONE).toInstant());
        ReflectionTestUtils.setField(serviceTarget, "clock", mutableClock());

        String key = "study_pg_" + UUID.randomUUID();
        long ownerId = insertUser(key + "_owner");
        long outsiderId = insertUser(key + "_outsider");
        long courseId = jdbc.queryForObject("""
            INSERT INTO course (title, description, status, view_count, enroll_count, created_at)
            VALUES (?, 'Study session integration course', 1, 0, 0, now())
            RETURNING id
            """, Long.class, key);
        jdbc.update("INSERT INTO enroll (user_id, course_id, created_at) VALUES (?, ?, now())",
            ownerId, courseId);
        fixture = new Fixture(ownerId, outsiderId, courseId);
    }

    @AfterEach
    void removeFixtureData() {
        try {
            if (fixture != null) {
                jdbc.update("DELETE FROM study_session WHERE user_id IN (?, ?)",
                    fixture.ownerId(), fixture.outsiderId());
                jdbc.update("DELETE FROM enroll WHERE user_id IN (?, ?)",
                    fixture.ownerId(), fixture.outsiderId());
                jdbc.update("DELETE FROM course WHERE id = ?", fixture.courseId());
                jdbc.update("DELETE FROM users WHERE id IN (?, ?)",
                    fixture.ownerId(), fixture.outsiderId());
            }
        } finally {
            restoreClock();
        }
    }

    @Test
    void pauseResumeCreditsCrossDaySecondsAndPreservesUserOwnership() {
        StudySession session = studySessionService.startSession(
            fixture.ownerId(), fixture.courseId(), null, null, "course", null);

        moveTo(NEXT_DAY_AFTER_PAUSE);
        StudySession paused = studySessionService.pauseSession(
            fixture.ownerId(), session.getId(), LocalDateTime.of(2035, 5, 5, 5, 5));
        assertThat(paused.getStatus()).isEqualTo(StudySessionStatus.PAUSED);
        assertThat(paused.getDurationSeconds()).isEqualTo(60);

        moveTo(NEXT_DAY_RESUME);
        StudySession resumed = studySessionService.resumeSession(
            fixture.ownerId(), session.getId(), LocalDateTime.MIN);
        assertThat(resumed.getStatus()).isEqualTo(StudySessionStatus.ACTIVE);
        assertThat(resumed.getId()).isEqualTo(session.getId());

        moveTo(NEXT_DAY_FINISH);
        StudySession finished = studySessionService.finishSession(
            fixture.ownerId(), session.getId(), LocalDateTime.MIN, StudySessionStatus.COMPLETED);
        assertThat(finished.getStatus()).isEqualTo(StudySessionStatus.COMPLETED);
        assertThat(finished.getDurationSeconds()).isEqualTo(120);

        List<DailyDuration> daily = studySessionService.summarizeDailyDuration(
            fixture.ownerId(), CROSS_DAY_START.minusMinutes(1));
        assertThat(daily)
            .extracting(DailyDuration::getStatDate, DailyDuration::getTotalSeconds)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 1, 1), 30L),
                org.assertj.core.groups.Tuple.tuple(LocalDate.of(2026, 1, 2), 90L));
        assertThat(studySessionMapper.sumTotalDurationForUser(fixture.ownerId())).isEqualTo(120L);

        assertThatThrownBy(() -> studySessionService.pauseSession(
            fixture.outsiderId(), session.getId(), null))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("不存在或无权访问");
        assertThat(studySessionMapper.selectById(session.getId()).getDurationSeconds()).isEqualTo(120);
    }

    @Test
    void finishClampsServerCreditedDurationAtFourHoursAndTimesOut() {
        StudySession session = studySessionService.startSession(
            fixture.ownerId(), fixture.courseId(), null, null, "course", null);
        LocalDateTime lastHeartbeat = CROSS_DAY_START.plusSeconds(10);
        jdbc.update("""
            UPDATE study_session
               SET start_at = ?, end_at = ?, duration_seconds = ?
             WHERE id = ?
            """, CROSS_DAY_START, lastHeartbeat, 14_390, session.getId());

        moveTo(lastHeartbeat.plusSeconds(30));
        StudySession finished = studySessionService.finishSession(
            fixture.ownerId(), session.getId(), LocalDateTime.of(2035, 5, 5, 5, 5),
            StudySessionStatus.COMPLETED);

        assertThat(finished.getDurationSeconds()).isEqualTo(14_400);
        assertThat(finished.getEndAt()).isEqualTo(lastHeartbeat.plusSeconds(10));
        assertThat(finished.getStatus()).isEqualTo(StudySessionStatus.TIMEOUT);
        assertThat(studySessionMapper.sumTotalDurationForUser(fixture.ownerId())).isEqualTo(14_400L);
    }

    @Test
    void realJwtControllerLifecycleCreditsOnlyTheOwnerAndRejectsRefreshTokens() throws Exception {
        TokenService.TokenPair owner = tokens(fixture.ownerId());
        TokenService.TokenPair outsider = tokens(fixture.outsiderId());

        var started = mockMvc.perform(post("/api/study-sessions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":" + fixture.courseId() + ",\"source\":\"course\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.status").value("ACTIVE"))
            .andReturn();
        long sessionId = objectMapper.readTree(started.getResponse().getContentAsString())
            .path("data").path("sessionId").asLong();
        assertThat(sessionId).isPositive();

        mockMvc.perform(put("/api/study-sessions/{id}/heartbeat", sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        mockMvc.perform(put("/api/study-sessions/{id}/pause", sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PAUSED"));
        mockMvc.perform(put("/api/study-sessions/{id}/resume", sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        mockMvc.perform(put("/api/study-sessions/{id}/heartbeat", sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsider.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(404));
        mockMvc.perform(put("/api/study-sessions/{id}/finish", sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.refreshToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"COMPLETED\"}"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/study-sessions/{id}/finish", sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"COMPLETED\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        assertThat(studySessionMapper.selectById(sessionId).getStatus()).isEqualTo(StudySessionStatus.COMPLETED);
    }

    private Clock mutableClock() {
        return new Clock() {
            @Override
            public ZoneId getZone() {
                return ZONE;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentTime.get();
            }
        };
    }

    private void moveTo(LocalDateTime time) {
        currentTime.set(time.atZone(ZONE).toInstant());
    }

    private void restoreClock() {
        if (serviceTarget != null && originalClock != null) {
            ReflectionTestUtils.setField(serviceTarget, "clock", originalClock);
        }
    }

    private TokenService.TokenPair tokens(long userId) {
        User user = new User();
        user.setId(userId);
        user.setRole("STUDENT");
        return tokenService.generateTokenPair(user);
    }

    private long insertUser(String username) {
        return jdbc.queryForObject("""
            INSERT INTO users (username, email, password_hash, role, nickname, created_at)
            VALUES (?, ?, 'noop', 'STUDENT', ?, now())
            RETURNING id
            """, Long.class, username, username + "@example.test", username);
    }

    private record Fixture(long ownerId, long outsiderId, long courseId) {
    }
}
