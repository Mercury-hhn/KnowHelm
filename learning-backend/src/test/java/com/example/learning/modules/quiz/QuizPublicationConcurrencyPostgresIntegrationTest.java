package com.example.learning.modules.quiz;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies the publish transaction waits for a concurrent quiz row lock. */
class QuizPublicationConcurrencyPostgresIntegrationTest extends AbstractIntegrationTest {

    @Autowired private QuizService quizService;
    @Autowired private UserMapper users;
    @Autowired private CourseMapper courses;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;

    private Long teacherId;
    private Long courseId;
    private Long quizId;

    @AfterEach
    void cleanup() {
        if (courseId != null) {
            jdbc.update("DELETE FROM course WHERE id = ?", courseId);
        }
        if (teacherId != null) {
            jdbc.update("DELETE FROM users WHERE id = ?", teacherId);
        }
    }

    @Test
    void publishWaitsForConcurrentQuizRowLockThenCommitsOnce() throws Exception {
        User teacher = new User();
        teacher.setUsername("quiz_pub_lock_" + UUID.randomUUID());
        teacher.setRole("TEACHER");
        teacher.setCreatedAt(LocalDateTime.now());
        users.insert(teacher);
        teacherId = teacher.getId();

        Course course = new Course();
        course.setTitle("Publication lock course");
        course.setTeacherId(teacherId);
        course.setCreatedAt(LocalDateTime.now());
        courses.insert(course);
        courseId = course.getId();

        Quiz quiz = quizService.create(teacherId, false,
            Map.of("courseId", courseId, "title", "Publication lock quiz", "durationMinutes", 20));
        quizId = quiz.getId();
        quizService.addQuestions(teacherId, false, quizId, List.of(Map.of(
            "type", "SINGLE", "content", "Lock question", "options", List.of("A", "B"),
            "answer", "A", "score", 1)));

        try (Connection blocker = dataSource.getConnection();
             PreparedStatement lock = blocker.prepareStatement("SELECT id FROM quiz WHERE id = ? FOR UPDATE")) {
            blocker.setAutoCommit(false);
            lock.setLong(1, quizId);
            lock.executeQuery().close();

            ExecutorService executor = Executors.newSingleThreadExecutor();
            try {
                Future<Quiz> publish = executor.submit(() -> quizService.publish(teacherId, false, quizId));
                Thread.sleep(250);
                assertThat(publish.isDone()).isFalse();
                blocker.commit();
                assertThat(publish.get(5, TimeUnit.SECONDS).getStatus()).isEqualTo("PUBLISHED");
            } finally {
                executor.shutdownNow();
            }
        }

        assertThat(jdbc.queryForObject("SELECT status FROM quiz WHERE id = ?", String.class, quizId))
            .isEqualTo("PUBLISHED");
    }
}
