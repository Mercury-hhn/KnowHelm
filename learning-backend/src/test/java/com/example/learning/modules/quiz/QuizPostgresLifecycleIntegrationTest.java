package com.example.learning.modules.quiz;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real PostgreSQL coverage for the quiz attempt state machine.
 *
 * <p>These tests intentionally do not depend on demo bootstrap data. Each test
 * owns its users, course, enrollment, quiz, questions, and knowledge point.</p>
 */
class QuizPostgresLifecycleIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private QuizService quizService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private Fixture fixture;

    @BeforeEach
    void createFixture() {
        transaction = new TransactionTemplate(transactionManager);
        fixture = transaction.execute(status -> {
            String key = "quiz_pg_" + UUID.randomUUID();
            long teacherId = insertUser(key + "_teacher", "TEACHER");
            long studentId = insertUser(key + "_student", "STUDENT");
            long outsiderId = insertUser(key + "_outsider", "STUDENT");
            long courseId = jdbc.queryForObject("""
                INSERT INTO course (title, teacher_id, status, created_at)
                VALUES ('Quiz lifecycle integration', ?, 1, now()) RETURNING id
                """, Long.class, teacherId);
            jdbc.update("INSERT INTO enroll (user_id, course_id, created_at) VALUES (?, ?, now())",
                studentId, courseId);
            long knowledgePointId = jdbc.queryForObject("""
                INSERT INTO knowledge_point (course_id, name, description, tags, created_at)
                VALUES (?, 'PostgreSQL locking', 'Quiz lifecycle knowledge point', 'quiz,locking', now())
                RETURNING id
                """, Long.class, courseId);
            return new Fixture(teacherId, studentId, outsiderId, courseId, knowledgePointId);
        });
    }

    @AfterEach
    void removeOnlyFixtureData() {
        if (fixture == null) {
            return;
        }
        transaction.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM quiz WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM knowledge_mastery_event WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM knowledge_mastery WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM knowledge_point WHERE id = ?", fixture.knowledgePointId());
            jdbc.update("DELETE FROM enroll WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM course WHERE id = ?", fixture.courseId());
            jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)",
                fixture.teacherId(), fixture.studentId(), fixture.outsiderId());
        });
    }

    @Test
    void concurrentStartsWaitOnPostgresUniqueKeyAndReuseOneAttempt() throws Exception {
        long quizId = createDraftQuiz(30);
        insertQuestion(quizId, "SHORT", "Explain PostgreSQL locking", null, 4, 0);
        quizService.publish(fixture.teacherId(), false, quizId);
        var executor = Executors.newFixedThreadPool(2);
        var firstInserted = new CountDownLatch(1);
        var releaseFirstCommit = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var secondPid = new AtomicInteger();
        try {
            var first = executor.submit(() -> transaction.execute(status -> {
                var attempt = quizService.startAttempt(fixture.studentId(), quizId);
                firstInserted.countDown();
                await(releaseFirstCommit);
                return attempt;
            }));
            assertThat(firstInserted.await(10, TimeUnit.SECONDS)).isTrue();

            var second = executor.submit(() -> transaction.execute(status -> {
                secondPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                secondStarted.countDown();
                return quizService.startAttempt(fixture.studentId(), quizId);
            }));
            assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean waitingOnLock = false;
            while (!waitingOnLock && System.nanoTime() < deadline) {
                waitingOnLock = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM pg_stat_activity
                         WHERE pid = ? AND wait_event_type = 'Lock'
                    )
                    """, Boolean.class, secondPid.get()));
                if (!waitingOnLock) {
                    Thread.sleep(25);
                }
            }
            assertThat(waitingOnLock)
                .as("second start waits on the first transaction's uncommitted unique-key insert")
                .isTrue();
            assertThat(second.isDone()).isFalse();

            releaseFirstCommit.countDown();
            var firstAttempt = first.get(10, TimeUnit.SECONDS);
            var secondAttempt = second.get(10, TimeUnit.SECONDS);
            assertThat(secondAttempt.getId()).isEqualTo(firstAttempt.getId());
            // PostgreSQL rounds timestamp values to microseconds, while the
            // first in-memory object can still carry Java nanoseconds.
            assertThat(Duration.between(firstAttempt.getStartedAt(), secondAttempt.getStartedAt())
                .abs().toNanos()).isLessThanOrEqualTo(1_000L);
            assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM quiz_attempt WHERE quiz_id = ? AND user_id = ?",
                Long.class, quizId, fixture.studentId())).isEqualTo(1L);
        } finally {
            releaseFirstCommit.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void submissionJsonbShortReviewAndDuplicateGuardsUpdateMasteryOnce() {
        long quizId = createDraftQuiz(30);
        long singleId = insertQuestion(quizId, "SINGLE", "PostgreSQL locking", "\"A\"", 4, 0);
        long shortId = insertQuestion(quizId, "SHORT", "Explain PostgreSQL locking", "\"reference\"", 6, 1);
        quizService.publish(fixture.teacherId(), false, quizId);
        var started = quizService.startAttempt(fixture.studentId(), quizId);

        var submitted = quizService.submit(fixture.studentId(), quizId,
            Map.of(String.valueOf(singleId), "A", String.valueOf(shortId), "student explanation"));
        assertThat(submitted.getId()).isEqualTo(started.getId());
        assertThat(submitted.getStatus()).isEqualTo("PENDING_REVIEW");
        assertThat(submitted.getScore()).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT answers ->> ? FROM quiz_attempt WHERE id = ?",
            String.class, String.valueOf(shortId), submitted.getId())).isEqualTo("student explanation");
        assertThat(eventCount("quiz_correct")).isEqualTo(1L);
        assertThat(eventCount("quiz_review_correct")).isZero();

        var reviewed = quizService.gradeAttempt(fixture.teacherId(), false, submitted.getId(), 10,
            "Clear explanation", Map.of(shortId, 6));
        assertThat(reviewed.getStatus()).isEqualTo("SUBMITTED");
        assertThat(reviewed.getScore()).isEqualTo(10);
        assertThat(reviewed.getFeedback()).isEqualTo("Clear explanation");
        assertThat(eventCount("quiz_review_correct")).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
            "SELECT correct_count FROM knowledge_mastery WHERE user_id = ? AND knowledge_point_id = ?",
            Integer.class, fixture.studentId(), fixture.knowledgePointId())).isEqualTo(2);

        assertThatThrownBy(() -> quizService.submit(fixture.studentId(), quizId,
            Map.of(String.valueOf(singleId), "A", String.valueOf(shortId), "again")))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("不能重复提交");
        assertThatThrownBy(() -> quizService.gradeAttempt(fixture.teacherId(), false, reviewed.getId(), 10,
            "Repeated review", Map.of(shortId, 6)))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("不在待批阅状态");
        assertThat(eventCount(null)).isEqualTo(2L);
    }

    @Test
    void expiredAttemptAndUnenrolledStudentAreRejected() {
        long quizId = createDraftQuiz(1);
        insertQuestion(quizId, "SINGLE", "PostgreSQL locking", "\"A\"", 4, 0);
        quizService.publish(fixture.teacherId(), false, quizId);
        var attempt = quizService.startAttempt(fixture.studentId(), quizId);
        jdbc.update("UPDATE quiz_attempt SET started_at = ? WHERE id = ?",
            LocalDateTime.now().minusMinutes(2), attempt.getId());

        assertThatThrownBy(() -> quizService.submit(fixture.studentId(), quizId, Map.of()))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("超时");
        assertThatThrownBy(() -> quizService.startAttempt(fixture.outsiderId(), quizId))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("加入课程");
        assertThat(jdbc.queryForObject("SELECT status FROM quiz_attempt WHERE id = ?", String.class, attempt.getId()))
            .isEqualTo("IN_PROGRESS");
    }

    private long createDraftQuiz(int durationMinutes) {
        var quiz = quizService.create(fixture.teacherId(), false, Map.of(
            "courseId", fixture.courseId(),
            "title", "Isolated quiz",
            "durationMinutes", durationMinutes));
        return quiz.getId();
    }

    private long insertQuestion(long quizId, String type, String content, String answer, int score, int sort) {
        return jdbc.queryForObject("""
            INSERT INTO quiz_question (quiz_id, type, content, options, answer, score, sort)
            VALUES (?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?, ?)
            RETURNING id
            """, Long.class, quizId, type, content, "[\"A\", \"B\"]", answer, score, sort);
    }

    private long eventCount(String sourceType) {
        if (sourceType == null) {
            return jdbc.queryForObject("""
                SELECT count(*) FROM knowledge_mastery_event
                 WHERE user_id = ? AND course_id = ?
                """, Long.class, fixture.studentId(), fixture.courseId());
        }
        return jdbc.queryForObject("""
            SELECT count(*) FROM knowledge_mastery_event
             WHERE user_id = ? AND course_id = ? AND source_type = ?
            """, Long.class, fixture.studentId(), fixture.courseId(), sourceType);
    }

    private long insertUser(String username, String role) {
        return jdbc.queryForObject("""
            INSERT INTO users (username, email, password_hash, role, nickname, created_at)
            VALUES (?, ?, 'noop', ?, ?, now()) RETURNING id
            """, Long.class, username, username + "@example.test", role, username);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for transaction release");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while coordinating transactions", interrupted);
        }
    }

    private record Fixture(long teacherId, long studentId, long outsiderId, long courseId, long knowledgePointId) {
    }
}
