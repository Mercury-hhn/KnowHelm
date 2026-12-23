package com.example.learning.modules.quiz;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.quiz.mapper.QuizQuestionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class QuizPublicationBoundaryTest {
    private final QuizMapper quizzes = mock(QuizMapper.class);
    private final QuizQuestionMapper questions = mock(QuizQuestionMapper.class);
    private final QuizService service = new QuizService(quizzes, questions, mock(QuizAttemptMapper.class),
        mock(CourseMapper.class), mock(EnrollMapper.class), mock(ClassMemberMapper.class),
        mock(KnowledgeMasteryService.class), new ObjectMapper(),
        mock(com.example.learning.modules.classroom.mapper.ClassroomMapper.class),
        mock(com.example.learning.modules.course.mapper.SectionMapper.class));

    private Quiz quiz(String status, Long owner) {
        Quiz quiz = new Quiz();
        quiz.setId(10L);
        quiz.setCreatedBy(owner);
        quiz.setStatus(status);
        return quiz;
    }

    @Test void editRechecksLockedStatusBeforeDeletingQuestions() {
        when(quizzes.selectById(10L)).thenReturn(quiz("DRAFT", 5L));
        when(quizzes.selectForUpdate(10L)).thenReturn(quiz("PUBLISHED", 5L));
        assertThatThrownBy(() -> service.addQuestions(5L, false, 10L, List.of()))
            .isInstanceOf(BizException.class).hasMessageContaining("草稿");
        verifyNoInteractions(questions);
    }

    @Test void editLocksBeforeReplacingTheCorrectQuizQuestions() {
        when(quizzes.selectById(10L)).thenReturn(quiz("DRAFT", 5L));
        when(quizzes.selectForUpdate(10L)).thenReturn(quiz("DRAFT", 5L));
        var saved = service.addQuestions(5L, false, 10L, List.of(Map.of(
            "type", "SINGLE", "content", "Choose", "options", List.of("Tree", "Graph"), "answer", "A", "score", 4)));
        var order = inOrder(quizzes, questions);
        order.verify(quizzes).selectById(10L);
        order.verify(quizzes).selectForUpdate(10L);
        order.verify(questions).delete(any());
        order.verify(questions).insertJsonb(saved.get(0));
        assertThat(saved.get(0).getQuizId()).isEqualTo(10L);
        assertThat(saved.get(0).getAnswer()).isEqualTo("\"A\"");
    }

    @Test void publishLocksBeforeWritingAndRepeatsAreIdempotent() {
        Quiz draft = quiz("DRAFT", 5L);
        when(quizzes.selectById(10L)).thenReturn(draft);
        when(quizzes.selectForUpdate(10L)).thenReturn(draft);
        QuizQuestion single = publicationQuestion("SINGLE", "\"A\"");
        QuizQuestion multi = publicationQuestion("MULTI", "[\"A\",\"B\"]");
        QuizQuestion shortAnswer = publicationQuestion("SHORT", null);
        when(questions.selectList(any())).thenReturn(List.of(single, multi, shortAnswer));
        assertThat(service.publish(5L, false, 10L).getStatus()).isEqualTo("PUBLISHED");
        assertThat(service.publish(5L, false, 10L)).isSameAs(draft);
        verify(quizzes, times(1)).updateById(draft);
        var order = inOrder(quizzes, questions);
        order.verify(quizzes).selectById(10L);
        order.verify(quizzes).selectForUpdate(10L);
        order.verify(questions).selectList(any());
        order.verify(quizzes).updateById(draft);
        verify(questions, times(1)).selectList(any());
    }

    private QuizQuestion publicationQuestion(String type, String answer) {
        QuizQuestion question = new QuizQuestion();
        question.setType(type);
        question.setContent("Question");
        question.setScore(4);
        question.setOptions("[\"Tree\",\"Graph\"]");
        question.setAnswer(answer);
        return question;
    }

    @Test void invalidDraftCannotBePublishedAndRemainsEditable() {
        Quiz draft = quiz("DRAFT", 5L);
        when(quizzes.selectById(10L)).thenReturn(draft);
        when(quizzes.selectForUpdate(10L)).thenReturn(draft);
        for (List<QuizQuestion> input : List.of(List.<QuizQuestion>of(),
            List.of(publicationQuestion("SINGLE", "\"C\"")),
            List.of(publicationQuestion("MULTI", "[\"A\",\"A\"]")))) {
            when(questions.selectList(any())).thenReturn(input);
            assertThatThrownBy(() -> service.publish(5L, false, 10L)).isInstanceOf(BizException.class);
            assertThat(draft.getStatus()).isEqualTo("DRAFT");
        }
        verify(quizzes, never()).updateById(any());
    }

    @Test void closedQuizCannotBeReopenedThroughPublish() {
        when(quizzes.selectById(10L)).thenReturn(quiz("CLOSED", 5L));
        when(quizzes.selectForUpdate(10L)).thenReturn(quiz("CLOSED", 5L));
        assertThatThrownBy(() -> service.publish(5L, false, 10L))
            .isInstanceOf(BizException.class).hasMessageContaining("草稿");
        verify(quizzes, never()).updateById(any());
    }

    @Test void nonOwnerIsRejectedBeforeAcquiringLock() {
        when(quizzes.selectById(10L)).thenReturn(quiz("DRAFT", 6L));
        assertThatThrownBy(() -> service.publish(5L, false, 10L)).isInstanceOf(BizException.class);
        verify(quizzes, never()).selectForUpdate(any());
        verify(quizzes, never()).updateById(any());
    }

    @Test void ownershipIsRecheckedAfterWaitingForLock() {
        when(quizzes.selectById(10L)).thenReturn(quiz("DRAFT", 5L));
        when(quizzes.selectForUpdate(10L)).thenReturn(quiz("DRAFT", 6L));
        assertThatThrownBy(() -> service.addQuestions(5L, false, 10L, List.of())).isInstanceOf(BizException.class);
        verifyNoInteractions(questions);
    }
}
