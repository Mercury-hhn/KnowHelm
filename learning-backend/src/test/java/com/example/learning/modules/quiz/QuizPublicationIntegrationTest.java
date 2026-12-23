package com.example.learning.modules.quiz;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.quiz.mapper.QuizQuestionMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class QuizPublicationIntegrationTest extends AbstractIntegrationTest {
    @Autowired private QuizService service;
    @Autowired private UserMapper users;
    @Autowired private CourseMapper courses;
    @Autowired private QuizQuestionMapper questions;
    @Autowired private QuizMapper quizzes;
    private Long teacherId;
    private Long courseId;

    @AfterEach void removeOnlyOwnedFixtures() {
        if (courseId != null) {
            quizzes.delete(new LambdaQueryWrapper<Quiz>().eq(Quiz::getCourseId, courseId));
            courses.deleteById(courseId);
        }
        if (teacherId != null) users.deleteById(teacherId);
    }

    @Test void publishedQuizKeepsPersistedQuestionsAndRepeatedPublicationIsSafe() {
        User teacher = new User();
        teacher.setUsername("quiz_publish_" + UUID.randomUUID());
        teacher.setPasswordHash("noop");
        teacher.setRole("TEACHER");
        teacher.setCreatedAt(LocalDateTime.now());
        users.insert(teacher);
        teacherId = teacher.getId();
        Course course = new Course();
        course.setTitle("Isolated publication boundary");
        course.setTeacherId(teacher.getId());
        course.setCreatedAt(LocalDateTime.now());
        courses.insert(course);
        courseId = course.getId();
        var quiz = service.create(teacher.getId(), false,
            Map.of("courseId", course.getId(), "title", "Publication boundary", "durationMinutes", 30));
        assertThatThrownBy(() -> service.publish(teacherId, false, quiz.getId()))
            .isInstanceOf(BizException.class).hasMessageContaining("至少需要一道题目");
        assertThat(quizzes.selectById(quiz.getId()).getStatus()).isEqualTo("DRAFT");
        service.addQuestions(teacherId, false, quiz.getId(), List.of(Map.of(
            "type", "SINGLE", "content", "Original question", "options", List.of("Tree", "Graph"),
            "answer", "C", "score", 4)));
        assertThatThrownBy(() -> service.publish(teacherId, false, quiz.getId()))
            .isInstanceOf(BizException.class).hasMessageContaining("有效选项字母");
        assertThat(quizzes.selectById(quiz.getId()).getStatus()).isEqualTo("DRAFT");
        assertThat(questions.selectList(new LambdaQueryWrapper<QuizQuestion>().eq(QuizQuestion::getQuizId, quiz.getId())))
            .singleElement().extracting(QuizQuestion::getAnswer).isEqualTo("\"C\"");
        service.addQuestions(teacher.getId(), false, quiz.getId(), List.of(Map.of(
            "type", "SINGLE", "content", "Original question", "options", List.of("Tree", "Graph"),
            "answer", "A", "score", 4)));
        assertThat(service.publish(teacher.getId(), false, quiz.getId()).getStatus()).isEqualTo("PUBLISHED");
        assertThat(service.publish(teacher.getId(), false, quiz.getId()).getStatus()).isEqualTo("PUBLISHED");
        assertThatThrownBy(() -> service.addQuestions(teacher.getId(), false, quiz.getId(), List.of()))
            .isInstanceOf(BizException.class).hasMessageContaining("草稿");
        var persisted = questions.selectList(new LambdaQueryWrapper<QuizQuestion>().eq(QuizQuestion::getQuizId, quiz.getId()));
        assertThat(persisted).hasSize(1);
        assertThat(persisted.get(0).getContent()).isEqualTo("Original question");
        assertThat(persisted.get(0).getAnswer()).isEqualTo("\"A\"");
    }
}
