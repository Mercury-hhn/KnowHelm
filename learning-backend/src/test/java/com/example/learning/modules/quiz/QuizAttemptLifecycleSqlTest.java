package com.example.learning.modules.quiz;

import com.example.learning.modules.quiz.entity.QuizAttempt;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class QuizAttemptLifecycleSqlTest {
    private JdbcTemplate jdbc;
    private SqlSessionFactory factory;

    @BeforeEach
    void isolatedDatabase() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:quiz_lifecycle_" + UUID.randomUUID()
            + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
            CREATE TABLE quiz_attempt(id BIGINT PRIMARY KEY, answers JSONB, score INT, status VARCHAR(24),
                submitted_at TIMESTAMP, feedback VARCHAR(1000), graded_by BIGINT, graded_at TIMESTAMP)
            """);
        jdbc.update("INSERT INTO quiz_attempt(id, status) VALUES(1, 'IN_PROGRESS')");
        var config = new Configuration(new Environment("isolated-test", new JdbcTransactionFactory(), source));
        config.addMapper(QuizAttemptMapper.class);
        factory = new SqlSessionFactoryBuilder().build(config);
    }

    @Test
    void submissionAndGradeAdvanceOnlyFromTheirExpectedState() {
        try (var session = factory.openSession(true)) {
            var mapper = session.getMapper(QuizAttemptMapper.class);
            var attempt = grade(8);
            assertThat(mapper.updateGrade(attempt)).isZero();
            attempt.setAnswers("{}");
            attempt.setStatus("PENDING_REVIEW");
            attempt.setSubmittedAt(LocalDateTime.now());
            assertThat(mapper.updateSubmissionJsonb(attempt)).isEqualTo(1);
            attempt.setScore(0);
            assertThat(mapper.updateSubmissionJsonb(attempt)).isZero();
            attempt.setScore(9);
            assertThat(mapper.updateGrade(attempt)).isEqualTo(1);
            attempt.setScore(1);
            assertThat(mapper.updateGrade(attempt)).isZero();
            assertThat(mapper.updateSubmissionJsonb(attempt)).isZero();
            assertThat(jdbc.queryForObject("SELECT score FROM quiz_attempt WHERE id=1", Integer.class)).isEqualTo(9);
            assertThat(jdbc.queryForObject("SELECT status FROM quiz_attempt WHERE id=1", String.class)).isEqualTo("SUBMITTED");
        }
    }

    @Test
    void twoCompetingReviewUpdatesHaveExactlyOneWinner() throws Exception {
        jdbc.update("UPDATE quiz_attempt SET status='PENDING_REVIEW' WHERE id=1");
        var start = new CountDownLatch(1);
        var ready = new CountDownLatch(2);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> updateConcurrently(start, ready, 8));
            var second = executor.submit(() -> updateConcurrently(start, ready, 9));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int a = first.get(5, TimeUnit.SECONDS);
            int b = second.get(5, TimeUnit.SECONDS);
            assertThat(a + b).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT score FROM quiz_attempt WHERE id=1", Integer.class))
                .isEqualTo(a == 1 ? 8 : 9);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private int updateConcurrently(CountDownLatch start, CountDownLatch ready, int score) throws Exception {
        try (var session = factory.openSession(true)) {
            var mapper = session.getMapper(QuizAttemptMapper.class);
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Barrier timeout");
            return mapper.updateGrade(grade(score));
        }
    }

    private static QuizAttempt grade(int score) {
        var attempt = new QuizAttempt();
        attempt.setId(1L);
        attempt.setScore(score);
        attempt.setFeedback("Reviewed");
        attempt.setGradedBy(5L);
        attempt.setGradedAt(LocalDateTime.now());
        return attempt;
    }
}
