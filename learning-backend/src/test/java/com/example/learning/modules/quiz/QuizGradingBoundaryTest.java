package com.example.learning.modules.quiz;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.entity.QuizAttempt;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.quiz.mapper.QuizQuestionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class QuizGradingBoundaryTest {
    private QuizMapper quizzes;
    private QuizQuestionMapper questions;
    private QuizAttemptMapper attempts;
    private KnowledgeMasteryService mastery;
    private QuizService service;
    private Quiz quiz;
    private QuizAttempt attempt;
    private List<QuizQuestion> questionList;

    @BeforeEach
    void setUp() throws Exception {
        quizzes = mock(QuizMapper.class);
        questions = mock(QuizQuestionMapper.class);
        attempts = mock(QuizAttemptMapper.class);
        mastery = mock(KnowledgeMasteryService.class);
        var enrollments = mock(EnrollMapper.class);
        when(enrollments.selectCount(any())).thenReturn(1L);
        var courses = mock(CourseMapper.class);
        var publishedCourse = new com.example.learning.modules.course.entity.Course();
        publishedCourse.setId(100L);
        publishedCourse.setStatus(1);
        when(courses.selectById(any())).thenReturn(publishedCourse);
        service = new QuizService(quizzes, questions, attempts, courses,
            enrollments, mock(ClassMemberMapper.class), mastery, new ObjectMapper(),
            mock(com.example.learning.modules.classroom.mapper.ClassroomMapper.class),
            mock(com.example.learning.modules.course.mapper.SectionMapper.class));
        quiz = new Quiz();
        quiz.setId(10L);
        quiz.setCreatedBy(5L);
        quiz.setStatus("PUBLISHED");
        quiz.setDurationMinutes(60);
        attempt = new QuizAttempt();
        attempt.setId(20L);
        attempt.setQuizId(10L);
        attempt.setUserId(3L);
        attempt.setScore(4);
        attempt.setStatus("PENDING_REVIEW");
        attempt.setStartedAt(LocalDateTime.now().minusMinutes(1));
        var objective = question(1L, "SINGLE", 4);
        objective.setAnswer(new ObjectMapper().writeValueAsString("A"));
        questionList = List.of(objective, question(2L, "SHORT", 6));
        when(quizzes.selectById(10L)).thenReturn(quiz);
        when(attempts.selectById(20L)).thenReturn(attempt);
        when(attempts.selectOne(any())).thenReturn(attempt);
        when(attempts.selectForUpdate(10L, 3L)).thenReturn(attempt);
        when(questions.selectList(any())).thenReturn(questionList);
    }

    @Test
    void successfulReviewWritesFinalTotalAndMasteryOnce() {
        when(attempts.updateGrade(any())).thenReturn(1);
        assertThat(service.gradeAttempt(5L, false, 20L, 9, " Good ", Map.of(2L, 5))).isSameAs(attempt);
        assertThat(attempt.getScore()).isEqualTo(9);
        assertThat(attempt.getFeedback()).isEqualTo("Good");
        assertThat(attempt.getGradedBy()).isEqualTo(5L);
        verify(mastery).recordQuizReview(3L, quiz, questionList, Map.of(2L, 5));
    }

    @Test
    void concurrentReviewLoserDoesNotRecordMastery() {
        when(attempts.updateGrade(any())).thenReturn(0);
        assertThatThrownBy(() -> service.gradeAttempt(5L, false, 20L, 9, null, Map.of(2L, 5)))
            .isInstanceOf(BizException.class).hasMessageContaining("已被批阅");
        verifyNoInteractions(mastery);
    }

    @Test
    void rejectsForeignObjectiveMissingAndOutOfRangePerQuestionScores() {
        for (Map<Long, Integer> scores : List.of(Map.of(2L, 5, 99L, 0), Map.of(1L, 4),
                Map.<Long, Integer>of(), Map.of(2L, 7), Map.of(2L, -1))) {
            assertThatThrownBy(() -> service.gradeAttempt(5L, false, 20L, 9, null, scores))
                .isInstanceOf(BizException.class);
        }
        verify(attempts, never()).updateGrade(any());
        verifyNoInteractions(mastery);
    }

    @Test
    void rejectsAnswersThatCannotBeSerializedBeforeWritingAttempt() {
        quiz.setCourseId(99L);
        QuizQuestion objective = question(1L, "SINGLE", 4);
        objective.setAnswer("\"A\"");
        when(questions.selectList(any())).thenReturn(List.of(objective));
        attempt.setStatus("IN_PROGRESS");
        when(attempts.updateSubmissionJsonb(any())).thenReturn(1);

        Map<String, Object> answers = new LinkedHashMap<>();
        answers.put("1", answers);

        assertThatThrownBy(() -> service.submit(3L, 10L, answers))
            .isInstanceOf(BizException.class).hasMessageContaining("答案格式");
        verify(attempts, never()).updateSubmissionJsonb(any());
        verifyNoInteractions(mastery);
    }

    @Test
    void rejectsTotalThatDisagreesWithObjectiveAndShortScores() {
        assertThatThrownBy(() -> service.gradeAttempt(5L, false, 20L, 8, null, Map.of(2L, 5)))
            .isInstanceOf(BizException.class).hasMessageContaining("客观题");
        verify(attempts, never()).updateGrade(any());
    }

    @Test
    void totalOnlyReviewRemainsSupportedWithoutInventingMastery() {
        when(attempts.updateGrade(any())).thenReturn(1);
        service.gradeAttempt(5L, false, 20L, 8, null, null);
        verify(attempts).updateGrade(attempt);
        verifyNoInteractions(mastery);
    }

    @Test
    void rejectsAnotherTeacherAndAlreadyGradedAttempt() {
        assertThatThrownBy(() -> service.gradeAttempt(6L, false, 20L, 9, null, null))
            .isInstanceOf(BizException.class).hasMessageContaining("无权");
        attempt.setStatus("SUBMITTED");
        assertThatThrownBy(() -> service.gradeAttempt(5L, false, 20L, 9, null, null))
            .isInstanceOf(BizException.class).hasMessageContaining("待批阅");
        verify(attempts, never()).updateGrade(any());
    }

    @Test
    void losingConcurrentSubmissionDoesNotRecordMastery() {
        quiz.setCourseId(100L);
        attempt.setStatus("IN_PROGRESS");
        when(attempts.updateSubmissionJsonb(any())).thenReturn(0);
        assertThatThrownBy(() -> service.submit(3L, 10L, Map.of("1", "A", "2", "Explanation")))
            .isInstanceOf(BizException.class).hasMessageContaining("状态已变化");
        verifyNoInteractions(mastery);
    }

    @Test
    void winningSubmissionRecordsOnlyItsOwnAnswers() {
        quiz.setCourseId(100L);
        attempt.setStatus("IN_PROGRESS");
        when(attempts.updateSubmissionJsonb(any())).thenReturn(1);
        var answers = Map.<String, Object>of("1", "A", "2", "Explanation");
        service.submit(3L, 10L, answers);
        assertThat(attempt.getScore()).isEqualTo(4);
        assertThat(attempt.getStatus()).isEqualTo("PENDING_REVIEW");
        verify(mastery).recordQuizSubmission(3L, quiz, questionList, answers);
    }

    @Test
    void controllerRejectsFractionalOverflowAndMalformedMapsInsteadOfTruncating() {
        var delegate = mock(QuizService.class);
        var controller = new QuizController(delegate);
        for (Object score : List.of(1.5d, new BigDecimal("4294967297"), -1, "8")) {
            assertThatThrownBy(() -> controller.gradeAttempt(20L, Map.of("score", score), null))
                .isInstanceOf(BizException.class);
        }
        for (Object detail : List.of(List.of(5), Map.of("2", 5.5), Map.of("02", 5), Map.of("-2", 5))) {
            assertThatThrownBy(() -> controller.gradeAttempt(20L, Map.of("score", 9, "questionScores", detail), null))
                .isInstanceOf(BizException.class);
        }
        verifyNoInteractions(delegate);
    }

    @Test
    void controllerForwardsExactIntegerScoresAndAuthenticatedTeacher() {
        var delegate = mock(QuizService.class);
        var principal = User.withUsername("5").password("unused").authorities("TEACHER").build();
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        new QuizController(delegate).gradeAttempt(20L,
            Map.of("score", 9, "questionScores", Map.of("2", 5)), auth);
        verify(delegate).gradeAttempt(5L, false, 20L, 9, null, Map.of(2L, 5));
    }

    private static QuizQuestion question(Long id, String type, int score) {
        var question = new QuizQuestion();
        question.setId(id);
        question.setQuizId(10L);
        question.setContent("Question " + id);
        question.setType(type);
        question.setScore(score);
        return question;
    }
}
