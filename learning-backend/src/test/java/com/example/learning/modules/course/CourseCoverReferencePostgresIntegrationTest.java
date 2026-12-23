package com.example.learning.modules.course;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.service.CourseService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Both public creation entry points must acquire the file lock in a real transaction. */
class CourseCoverReferencePostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired private CourseService courseService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;

    private final String key = "course_cover_lock_" + UUID.randomUUID();
    private Long teacherId;

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM course WHERE title = ?", key);
        if (teacherId != null) jdbc.update("DELETE FROM users WHERE id = ?", teacherId);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void courseCreationWaitsForCoverCleanupLock(boolean compatibilityOverload) throws Exception {
        teacherId = jdbc.queryForObject(
            "INSERT INTO users(username, role, created_at) VALUES (?, 'TEACHER', now()) RETURNING id",
            Long.class, key);
        String relativePath = "covers/" + UUID.randomUUID() + ".png";
        Course payload = new Course();
        payload.setTitle(key);
        payload.setCover("/files/" + relativePath);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection blocker = dataSource.getConnection();
             PreparedStatement lock = blocker.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")) {
            blocker.setAutoCommit(false);
            lock.setString(1, relativePath);
            lock.executeQuery().close();
            Future<Course> creation = executor.submit(() -> compatibilityOverload
                ? courseService.createCourse(payload, teacherId)
                : courseService.createCourse(payload, teacherId, false));
            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (System.nanoTime() < deadline && !creation.isDone()
                    && jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE wait_event = 'advisory'",
                        Integer.class) == 0) {
                    Thread.sleep(20);
                }
                assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM pg_stat_activity WHERE wait_event = 'advisory'", Integer.class)).isPositive();
                assertThat(creation).isNotDone();
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM course WHERE title = ?", Integer.class, key)).isZero();
            } finally {
                blocker.commit();
            }
            Course saved = creation.get(5, TimeUnit.SECONDS);
            assertThat(saved.getId()).isNotNull();
            assertThat(jdbc.queryForObject("SELECT cover FROM course WHERE id = ?", String.class, saved.getId()))
                .isEqualTo(payload.getCover());
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }
}
