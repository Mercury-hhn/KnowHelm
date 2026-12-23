package com.example.learning.modules.quiz;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.quiz.mapper.QuizQuestionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class QuizQuestionInputBoundaryTest {
    private final QuizMapper quizzes = mock(QuizMapper.class);
    private final QuizQuestionMapper questions = mock(QuizQuestionMapper.class);
    private final QuizService service = new QuizService(quizzes, questions, mock(QuizAttemptMapper.class),
        mock(CourseMapper.class), mock(EnrollMapper.class), mock(ClassMemberMapper.class),
        mock(KnowledgeMasteryService.class), new ObjectMapper(),
        mock(com.example.learning.modules.classroom.mapper.ClassroomMapper.class),
        mock(com.example.learning.modules.course.mapper.SectionMapper.class));

    private void draftQuiz() {
        Quiz quiz = new Quiz();
        quiz.setId(10L);
        quiz.setCreatedBy(5L);
        quiz.setStatus("DRAFT");
        when(quizzes.selectById(10L)).thenReturn(quiz);
        when(quizzes.selectForUpdate(10L)).thenReturn(quiz);
    }

    private Map<String, Object> question(Object score, Object content, Object answer) {
        return Map.of("type", "SINGLE", "content", content, "options", List.of("A", "B"),
            "answer", answer, "score", score);
    }

    @Test
    void rejectsFractionalScoreBeforeReplacingExistingQuestions() {
        draftQuiz();
        assertThatThrownBy(() -> service.addQuestions(5L, false, 10L,
            List.of(question(1.5, "Question", "A"))))
            .isInstanceOf(BizException.class).hasMessageContaining("整数");
        verifyNoInteractions(questions);
    }

    @Test
    void rejectsOverflowScoreBeforeReplacingExistingQuestions() {
        draftQuiz();
        assertThatThrownBy(() -> service.addQuestions(5L, false, 10L,
            List.of(question(new BigInteger("2147483648"), "Question", "A"))))
            .isInstanceOf(BizException.class).hasMessageContaining("整数");
        verifyNoInteractions(questions);
    }

    @Test
    void rejectsBlankContentBeforeReplacingExistingQuestions() {
        draftQuiz();
        assertThatThrownBy(() -> service.addQuestions(5L, false, 10L,
            List.of(question(5, "   ", "A"))))
            .isInstanceOf(BizException.class).hasMessageContaining("非空");
        verifyNoInteractions(questions);
    }

    @Test
    void rejectsMalformedJsonBeforeReplacingExistingQuestions() {
        draftQuiz();
        assertThatThrownBy(() -> service.addQuestions(5L, false, 10L,
            List.of(question(5, "Question", "[invalid"))))
            .isInstanceOf(BizException.class).hasMessageContaining("JSON");
        verifyNoInteractions(questions);
    }

    @Test
    void validatesEveryQuestionBeforeDeletingExistingQuestions() {
        draftQuiz();
        List<Map<String, Object>> input = List.of(
            question(5, "Valid", "A"), question(1.25, "Invalid", "B"));
        assertThatThrownBy(() -> service.addQuestions(5L, false, 10L, input))
            .isInstanceOf(BizException.class);
        verifyNoInteractions(questions);
    }

    @Test
    void validQuestionsStillReplaceAndInsertAfterValidation() {
        draftQuiz();
        var saved = service.addQuestions(5L, false, 10L,
            List.of(question(5, "Question", "A")));
        verify(questions).delete(any());
        verify(questions).insertJsonb(saved.get(0));
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getScore()).isEqualTo(5);
        assertThat(saved.get(0).getAnswer()).isEqualTo("\"A\"");
    }
}
