package com.example.learning.modules.quiz;

import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.quiz.entity.QuizAttempt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class QuizGradeFeedbackInputTest {
    private final QuizService service = mock(QuizService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new QuizController(service))
        .setControllerAdvice(new GlobalExceptionHandler()).build();

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "true", "12"})
    void rejectsNonTextFeedback(String feedback) throws Exception {
        request("{\"score\":9,\"feedback\":" + feedback + "}", 400);
        verifyNoInteractions(service);
    }

    @Test void rejectsOverlongFeedback() throws Exception {
        request("{\"score\":9,\"feedback\":\"" + "x".repeat(1001) + "\"}", 400);
        verifyNoInteractions(service);
    }

    @Test void acceptsTextAndPreservesScoreOnlyCompatibility() throws Exception {
        when(service.gradeAttempt(eq(7L), eq(false), eq(20L), eq(9), nullable(String.class), isNull()))
            .thenReturn(new QuizAttempt());
        request("{\"score\":9,\"feedback\":\"请补充推导过程。\"}", 0);
        verify(service).gradeAttempt(7L, false, 20L, 9, "请补充推导过程。", null);
        request("{\"score\":9}", 0);
        verify(service).gradeAttempt(7L, false, 20L, 9, null, null);
        request("{\"score\":9,\"feedback\":\"" + "x".repeat(1000) + "\"}", 0);
        verify(service).gradeAttempt(7L, false, 20L, 9, "x".repeat(1000), null);
    }

    private void request(String body, int expectedCode) throws Exception {
        var user = User.withUsername("7").password("").authorities("TEACHER").build();
        mvc.perform(put("/api/quizzes/attempts/20/grade").contentType(MediaType.APPLICATION_JSON)
                .content(body).principal(new UsernamePasswordAuthenticationToken(user, "", user.getAuthorities())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(expectedCode));
    }
}
