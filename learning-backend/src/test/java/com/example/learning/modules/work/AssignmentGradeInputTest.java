package com.example.learning.modules.work;

import com.example.learning.ai.AiService;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.controller.AssignmentController;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.PlagiarismService;
import com.example.learning.storage.FileStorageService;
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

class AssignmentGradeInputTest {
    private final AssignmentService service = mock(AssignmentService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AssignmentController(
        service, mock(FileStorageService.class), mock(AiService.class), mock(UserService.class),
        mock(PlagiarismService.class), mock(org.springframework.context.ApplicationEventPublisher.class)))
        .setControllerAdvice(new GlobalExceptionHandler()).build();

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "80.0", "2147483648", "null", "\"80\"", "{}", "-1", "101"})
    void invalidScoresDoNotGrade(String score) throws Exception {
        request("{\"score\":" + score + "}", 400);
        verifyNoInteractions(service);
    }

    @Test void acceptsFeedbackAndKeepsScoreOnlyClientsCompatible() throws Exception {
        when(service.grade(eq(7L), eq(false), eq(9L), anyInt(), nullable(String.class), eq(false)))
            .thenReturn(new Submission());
        request("{\"score\":80,\"comment\":\"请补充边界条件。\"}", 0);
        verify(service).grade(7L, false, 9L, 80, "请补充边界条件。", false);
        request("{\"score\":0}", 0);
        verify(service).grade(7L, false, 9L, 0, null, false);
    }

    @Test void rejectsStructuredOrOverlongFeedbackBeforeGrading() throws Exception {
        request("{\"score\":80,\"comment\":{}}", 400);
        request("{\"score\":80,\"comment\":\"" + "x".repeat(1001) + "\"}", 400);
        verifyNoInteractions(service);
    }

    private void request(String body, int expectedCode) throws Exception {
        var user = User.withUsername("7").password("").authorities("TEACHER").build();
        mvc.perform(put("/api/submissions/9/score").contentType(MediaType.APPLICATION_JSON)
                .content(body).principal(new UsernamePasswordAuthenticationToken(user, "", user.getAuthorities())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(expectedCode));
    }
}
