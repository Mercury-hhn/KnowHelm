package com.example.learning.modules.quiz;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.entity.QuizAttempt;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.quiz.mapper.QuizQuestionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class QuizStartAttemptTest {
    private QuizAttemptMapper attempts;
    private QuizService service;
    private Quiz quiz;

    @BeforeEach
    void setUp() {
        var quizzes = mock(QuizMapper.class);
        attempts = mock(QuizAttemptMapper.class);
        var enrollments = mock(EnrollMapper.class);
        when(enrollments.selectCount(any())).thenReturn(1L);
        quiz = new Quiz();
        quiz.setId(10L);
        quiz.setCourseId(100L);
        quiz.setStatus("PUBLISHED");
        quiz.setDurationMinutes(10);
        when(quizzes.selectById(10L)).thenReturn(quiz);
        var courses = mock(CourseMapper.class);
        var publishedCourse = new com.example.learning.modules.course.entity.Course();
        publishedCourse.setId(100L);
        publishedCourse.setStatus(1);
        when(courses.selectById(100L)).thenReturn(publishedCourse);
        service = new QuizService(quizzes, mock(QuizQuestionMapper.class), attempts,
            courses, enrollments, mock(ClassMemberMapper.class),
            mock(KnowledgeMasteryService.class), new ObjectMapper(),
            mock(com.example.learning.modules.classroom.mapper.ClassroomMapper.class),
            mock(com.example.learning.modules.course.mapper.SectionMapper.class));
    }

    @Test
    void existingAttemptIsReturnedWithoutResettingItsTimerOrAnswers() {
        var existing = existingAttempt();
        when(attempts.selectOne(any())).thenReturn(existing);
        assertThat(service.startAttempt(3L, 10L)).isSameAs(existing);
        verify(attempts).selectOne(any());
        verify(attempts, never()).insertIfAbsent(any());
        verifyNoMoreInteractions(attempts);
    }

    @Test
    void newAttemptReturnsTheGeneratedIdAndStartTime() {
        when(attempts.insertIfAbsent(any())).thenAnswer(call -> {
            QuizAttempt row = call.getArgument(0);
            row.setId(20L);
            return 1;
        });
        var started = service.startAttempt(3L, 10L);
        assertThat(started.getId()).isEqualTo(20L);
        assertThat(started.getQuizId()).isEqualTo(10L);
        assertThat(started.getUserId()).isEqualTo(3L);
        assertThat(started.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(started.getStartedAt()).isNotNull();
        assertThat(started.getRemainingSeconds()).isBetween(598L, 600L);
        verify(attempts).selectOne(any());
        verify(attempts).insertIfAbsent(started);
        verifyNoMoreInteractions(attempts);
    }

    @Test
    void duplicateStartReturnsTheConcurrentWinnerIncludingItsSubmittedState() {
        var existing = existingAttempt();
        when(attempts.selectOne(any())).thenReturn(null, existing);
        when(attempts.insertIfAbsent(any())).thenReturn(0);
        assertThat(service.startAttempt(3L, 10L)).isSameAs(existing);
        assertThat(existing.getStatus()).isEqualTo("SUBMITTED");
        assertThat(existing.getScore()).isEqualTo(8);
        assertThat(existing.getAnswers()).isEqualTo("{\"1\":\"A\"}");
        verify(attempts, times(2)).selectOne(any());
        verify(attempts).insertIfAbsent(any());
        verifyNoMoreInteractions(attempts);
    }

    @Test
    void missingConflictWinnerFailsInsteadOfReturningAnUnsavedAttempt() {
        when(attempts.insertIfAbsent(any())).thenReturn(0);
        assertThatThrownBy(() -> service.startAttempt(3L, 10L))
            .isInstanceOf(BizException.class).hasMessageContaining("状态已变化");
    }

    @Test
    void unrelatedIntegrityFailurePropagatesWithoutQueryingTheFailedTransaction() {
        var failure = new DataIntegrityViolationException("foreign key failure");
        when(attempts.insertIfAbsent(any())).thenThrow(failure);
        assertThatThrownBy(() -> service.startAttempt(3L, 10L)).isSameAs(failure);
        verify(attempts).selectOne(any());
        verify(attempts).insertIfAbsent(any());
        verifyNoMoreInteractions(attempts);
    }

    @Test
    void resumedAttemptUsesOriginalStartAndQuizDeadline() {
        var existing = existingAttempt();
        existing.setStatus("IN_PROGRESS");
        when(attempts.selectOne(any())).thenReturn(existing);
        assertThat(service.startAttempt(3L, 10L).getRemainingSeconds()).isBetween(298L, 300L);
        quiz.setEndAt(LocalDateTime.now().plusSeconds(40));
        assertThat(service.startAttempt(3L, 10L).getRemainingSeconds()).isBetween(38L, 40L);
        verify(attempts, never()).insertIfAbsent(any());
    }

    @Test
    void elapsedAndPendingReviewAttemptsHaveZeroRemainingTime() {
        var existing = existingAttempt();
        existing.setStatus("IN_PROGRESS");
        existing.setStartedAt(LocalDateTime.now().minusMinutes(20));
        when(attempts.selectOne(any())).thenReturn(existing);
        assertThat(service.startAttempt(3L, 10L).getRemainingSeconds()).isZero();
        existing.setStatus("PENDING_REVIEW");
        assertThat(service.startAttempt(3L, 10L).getRemainingSeconds()).isZero();
    }

    private static QuizAttempt existingAttempt() {
        var attempt = new QuizAttempt();
        attempt.setId(20L);
        attempt.setQuizId(10L);
        attempt.setUserId(3L);
        attempt.setStatus("SUBMITTED");
        attempt.setScore(8);
        attempt.setAnswers("{\"1\":\"A\"}");
        attempt.setStartedAt(LocalDateTime.now().minusMinutes(5));
        return attempt;
    }
}
