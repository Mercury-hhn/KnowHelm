package com.example.learning.modules.work;

import com.example.learning.ai.AiService;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.controller.AssignmentController;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.AssignmentGradingSubService.GradeSnapshot;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.service.PlagiarismService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssignmentAiGradeInputTest {
    private final AssignmentService assignments = mock(AssignmentService.class);
    private final AiService ai = mock(AiService.class);
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new AssignmentController(assignments, mock(FileStorageService.class), ai,
            mock(UserService.class), mock(PlagiarismService.class),
            mock(org.springframework.context.ApplicationEventPublisher.class)))
        .setControllerAdvice(new GlobalExceptionHandler()).build();

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101, 1000})
    void rejectsUnsupportedMaxScoreBeforeLoadingAssignment(int maxScore) throws Exception {
        var user = User.withUsername("2").password("").authorities("TEACHER").build();
        mvc.perform(post("/api/ai/grade").contentType(MediaType.APPLICATION_JSON)
                .content("{\"assignmentId\":9,\"userId\":7,\"submissionId\":11,\"maxScore\":" + maxScore + "}")
                .principal(new UsernamePasswordAuthenticationToken(user, "", user.getAuthorities())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(assignments, ai);
    }

    @Test
    void capturesSnapshotBeforeProviderCallAndReturnsConflictWithoutSuccessResult() throws Exception {
        var assignment = new Assignment();
        assignment.setId(9L);
        var submission = new Submission();
        submission.setId(11L);
        submission.setAssignmentId(9L);
        submission.setUserId(7L);
        submission.setContent("old answer");
        var expected = GradeSnapshot.from(submission);
        when(assignments.assertAssignmentOwnedBy(2L, 9L, false)).thenReturn(assignment);
        when(assignments.assertSubmissionOwnedBy(2L, 11L, false)).thenReturn(submission);
        when(ai.grade("old answer", null, 100)).thenAnswer(call -> {
            submission.setContent("new answer");
            return new AiService.GradeResult(90, "AI feedback");
        });
        when(assignments.gradeAi(2L, false, expected, 90, "AI feedback"))
            .thenThrow(new BizException(409, "提交内容或评分已变化，请刷新后重新进行AI评分"));
        var user = User.withUsername("2").password("").authorities("TEACHER").build();
        mvc.perform(post("/api/ai/grade").contentType(MediaType.APPLICATION_JSON)
                .content("{\"assignmentId\":9,\"userId\":7,\"submissionId\":11,\"maxScore\":100}")
                .principal(new UsernamePasswordAuthenticationToken(user, "", user.getAuthorities())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(409))
            .andExpect(jsonPath("$.data").doesNotExist());
        verify(assignments).gradeAi(2L, false, expected, 90, "AI feedback");
    }
}
