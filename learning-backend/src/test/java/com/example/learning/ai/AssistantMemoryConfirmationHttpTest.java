package com.example.learning.ai;

import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssistantMemoryConfirmationHttpTest {
    private MockMvc mvc;
    private AssistantMemoryMapper mapper;
    private AssistantMemory suggestion;
    private Authentication student;

    @BeforeEach
    void setUp() {
        mapper = mock(AssistantMemoryMapper.class);
        suggestion = new AssistantMemory();
        suggestion.setId(1L);
        suggestion.setUserId(7L);
        suggestion.setScopeType("account");
        suggestion.setStatus("suggestion");
        suggestion.setContent("Use examples");
        when(mapper.lockOwned(1L, 7L)).thenReturn(suggestion);
        AssistantFeatureRegistry registry = new AssistantFeatureRegistry();
        AssistantMemoryService service = new AssistantMemoryService(mapper,
            mock(AssistantMemoryUsageMapper.class), mock(AssistantSessionMapper.class),
            mock(AssistantSessionMessageMapper.class), mock(LearnService.class),
            mock(AiModelInvoker.class), mock(CourseMapper.class), registry);
        AiController controller = new AiController(mock(AiService.class), mock(LearnService.class),
            mock(AiModelInvoker.class), mock(CourseMapper.class), mock(AssistantSessionService.class),
            mock(InnovationMetricService.class), registry, service,
            mock(AssistantChatTurnOrchestrator.class), mock(AssistantSavedAssetService.class));
        mvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        student = new TestingAuthenticationToken(
            new User("7", "noop", List.of()), null, "STUDENT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "deactivated"})
    void ordinaryEditCannotChangeSuggestionStatus(String nextStatus) throws Exception {
        mvc.perform(put("/api/ai/assistant/memories/1").principal(student)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + nextStatus + "\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        verify(mapper, never()).updateEditable(any());
        assertThat(suggestion.getStatus()).isEqualTo("suggestion");
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "deactivated"})
    void statusEndpointCannotChangeSuggestionStatus(String nextStatus) throws Exception {
        mvc.perform(patch("/api/ai/assistant/memories/1/status").principal(student)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + nextStatus + "\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        verify(mapper, never()).updateStatus(any(), any(), any(), any());
        assertThat(suggestion.getStatus()).isEqualTo("suggestion");
    }

    @Test
    void contentEditKeepsSuggestionUntilExplicitConfirmation() throws Exception {
        mvc.perform(put("/api/ai/assistant/memories/1").principal(student)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Use two examples\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.status").value("suggestion"))
            .andExpect(jsonPath("$.data.content").value("Use two examples"));
        mvc.perform(post("/api/ai/assistant/memories/1/confirm").principal(student))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.status").value("active"));
        verify(mapper).updateEditable(any());
        verify(mapper).updateStatus(1L, 7L, "active", suggestion.getUpdatedAt());
    }
}
