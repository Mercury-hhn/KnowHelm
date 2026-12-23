package com.example.learning.ai;

import com.example.learning.ai.controller.GroundedAnswerController;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(SpringExtension.class)
class AiControllerTurnContractTest {

    private MockMvc mockMvc;
    private Authentication student;
    private AiService aiService;
    private LearnService learnService;
    private EvidenceChainService evidenceChainService;
    private CourseMapper courseMapper;
    private AssistantSessionService assistantSessionService;
    private AssistantMemoryService assistantMemoryService;
    private AssistantChatTurnOrchestrator assistantChatTurnOrchestrator;
    private AssistantSavedAssetService assistantSavedAssetService;
    private InnovationMetricService innovationMetricService;
    private AdminSettings adminSettings;

    @BeforeEach
    void setUp() {
        aiService = mock(AiService.class);
        learnService = mock(LearnService.class);
        evidenceChainService = mock(EvidenceChainService.class);
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        courseMapper = mock(CourseMapper.class);
        assistantSessionService = mock(AssistantSessionService.class);
        assistantMemoryService = mock(AssistantMemoryService.class);
        assistantChatTurnOrchestrator = mock(AssistantChatTurnOrchestrator.class);
        assistantSavedAssetService = mock(AssistantSavedAssetService.class);
        innovationMetricService = mock(InnovationMetricService.class);
        AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
        adminSettings = new AdminSettings();
        adminSettings.setEnableAi(true);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(adminSettings);
        AdminSettingsService settingsService = new AdminSettingsService(settingsMapper);
        AssistantFeatureRegistry assistantFeatureRegistry = disabledRegistry();
        AiController aiController = new AiController(
            aiService,
            learnService,
            invoker,
            courseMapper,
            assistantSessionService,
            innovationMetricService,
            assistantFeatureRegistry,
            assistantMemoryService,
            assistantChatTurnOrchestrator,
            assistantSavedAssetService
        );
        GroundedAnswerController groundedAnswerController = new GroundedAnswerController(
            aiService,
            learnService,
            invoker,
            courseMapper,
            innovationMetricService,
            assistantFeatureRegistry,
            objectProvider(evidenceChainService),
            settingsService
        );
        when(invoker.isMock()).thenReturn(true);
        when(courseMapper.selectById(1L)).thenReturn(course(1L));
        when(courseMapper.selectById(2L)).thenReturn(course(2L));
        when(learnService.enrolled(1L, 1L)).thenReturn(true);
        when(evidenceChainService.collectCourseEvidence(eq(1L), eq(1L), any()))
            .thenReturn(List.of());
        when(evidenceChainService.collectCourseEvidence(eq(1L), eq(1L), eq("Grounded with evidence")))
            .thenReturn(List.of(new EvidenceItem(
                "rag_chunk", 10L, "资料 A", "证据片段", "resource",
                1L, null, 10L, null
            )));
        when(evidenceChainService.collectCourseEvidence(eq(1L), eq(1L), eq("Grounded with explicit valid evidence")))
            .thenReturn(List.of(new EvidenceItem(
                "course_resource", 12L, "显式有效资料", "精确证据", "resource",
                1L, null, 12L, null, true, null
            )));
        when(evidenceChainService.collectCourseEvidence(eq(1L), eq(1L), eq("Grounded with invalid evidence")))
            .thenReturn(List.of(new EvidenceItem(
                "rag_chunk", 11L, "资料 B", "无效证据", "resource",
                1L, null, 11L, null, false, "RESOLVER_FAILED"
            )));
        when(evidenceChainService.collectCourseEvidence(eq(1L), eq(1L), eq("Fallback only evidence")))
            .thenReturn(List.of(new EvidenceItem(
                "course_section", 20L, "章节兜底", "课程章节：第一节。",
                "section", 1L, 20L, null, null
            )));
        when(aiService.assistantChatWithSources(eq(1L), eq(1L), any(), any()))
            .thenReturn(new AiController.AssistantChatResponse("Mock answer", List.of(), List.of()));
        when(aiService.assistantChatWithSources(eq(1L), eq(1L), eq("Grounded with evidence"), any()))
            .thenReturn(new AiController.AssistantChatResponse(
                "Grounded answer",
                List.of(),
                List.of()
            ));
        when(aiService.assistantChatWithSources(eq(1L), eq(1L), eq("Grounded with explicit valid evidence"), any()))
            .thenReturn(new AiController.AssistantChatResponse(
                "Grounded answer",
                List.of(),
                List.of()
            ));
        when(aiService.groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Grounded with evidence"), anyList(), any()))
            .thenReturn(new AiController.AssistantChatResponse(
                "Grounded answer",
                List.of(),
                List.of(new EvidenceItem(
                    "different", 999L, "不应返回的证据", "不应返回的片段", "test",
                    1L, null, null, null
                ))
            ));
        when(aiService.groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Grounded with explicit valid evidence"), anyList(), any()))
            .thenReturn(new AiController.AssistantChatResponse(
                "Grounded answer",
                List.of(),
                List.of()
            ));
        AiController.AssistantMemoryView suggestion = new AiController.AssistantMemoryView(
            1L, 1L, "course", "suggestion", "请记住：以后先给例题",
            11L, null, "turn-1", 0, null, null, null, null);
        when(aiService.assistantChatWithSources(eq(1L), eq(1L), any(), any(), eq(11L), eq("turn-1")))
            .thenReturn(new AiController.AssistantChatResponse("Mock answer", List.of(), List.of(), List.of(suggestion)));
        when(aiService.assistantChatWithSources(eq(1L), any(), any()))
            .thenReturn(new AiController.AssistantChatResponse("Mock answer", List.of(), List.of()));
        mockMvc = MockMvcBuilders.standaloneSetup(aiController, groundedAnswerController)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
        student = new TestingAuthenticationToken(
            User.withUsername("1").password("n/a").authorities("STUDENT").build(),
            "n/a",
            "STUDENT"
        );
    }

    @Test
    void disabledGroundedAnswerStopsBeforeEvidenceRetrievalAndModel() throws Exception {
        adminSettings.setEnableAi(false);
        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Grounded with evidence\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(503)));
        verifyNoInteractions(evidenceChainService, aiService, innovationMetricService);
    }

    @Test
    void featureSnapshotExposesReleaseSwitches() throws Exception {
        mockMvc.perform(get("/api/ai/assistant/features").principal(student))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.workspace", is(false)))
            .andExpect(jsonPath("$.data.context", is(false)))
            .andExpect(jsonPath("$.data.activity", is(false)))
            .andExpect(jsonPath("$.data.save", is(false)))
            .andExpect(jsonPath("$.data.memory.enabled", is(false)))
            .andExpect(jsonPath("$.data.memory.suggestions", is(false)))
            .andExpect(jsonPath("$.data.memory.application", is(false)));
    }

    @Test
    void workspaceOffAllowsStatelessChatButRejectsSessionWrites() throws Exception {
        mockMvc.perform(post("/api/ai/assistant/chat")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Help me\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.answer", containsString("Mock")))
            .andExpect(jsonPath("$.data.memorySuggestions.length()", is(0)));

        mockMvc.perform(post("/api/ai/assistant/chat")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"请记住：以后先给例题\",\"sessionId\":11,\"turnId\":\"turn-1\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(AssistantFeatureRegistry.FEATURE_DISABLED_CODE)))
            .andExpect(jsonPath("$.msg", is("AI_ASSISTANT_FEATURE_DISABLED:workspace")));

        mockMvc.perform(post("/api/ai/assistant/sessions")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"title\":\"blocked\",\"messages\":[]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(AssistantFeatureRegistry.FEATURE_DISABLED_CODE)))
            .andExpect(jsonPath("$.msg", is("AI_ASSISTANT_FEATURE_DISABLED:workspace")));

        mockMvc.perform(put("/api/ai/assistant/sessions/1")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"title\":\"blocked\",\"messages\":[]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(AssistantFeatureRegistry.FEATURE_DISABLED_CODE)))
            .andExpect(jsonPath("$.msg", is("AI_ASSISTANT_FEATURE_DISABLED:workspace")));

        verify(evidenceChainService, never()).collectCourseEvidence(any(), any(), any());
    }

    @Test
    void saveOffStillAllowsSessionCreateAndUpdateButBlocksSavedAssets() throws Exception {
        AssistantFeatureRegistry registry = saveDisabledWorkspaceEnabledRegistry();
        AiController controller = new AiController(
            aiService,
            learnService,
            mock(AiModelInvoker.class),
            courseMapper,
            assistantSessionService,
            innovationMetricService,
            registry,
            assistantMemoryService,
            assistantChatTurnOrchestrator,
            assistantSavedAssetService
        );
        MockMvc localMockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
        AiController.AssistantSessionDetail detail = new AiController.AssistantSessionDetail(
            7L,
            1L,
            "My session",
            null,
            null,
            List.of()
        );
        when(assistantSessionService.createSession(eq(1L), any())).thenReturn(detail);
        when(assistantSessionService.updateSession(eq(1L), eq(7L), any())).thenReturn(detail);

        localMockMvc.perform(post("/api/ai/assistant/sessions")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"title\":\"My session\",\"messages\":[]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.id", is(7)))
            .andExpect(jsonPath("$.data.title", is("My session")));

        localMockMvc.perform(put("/api/ai/assistant/sessions/7")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"title\":\"My session\",\"messages\":[]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.id", is(7)))
            .andExpect(jsonPath("$.data.title", is("My session")));

        localMockMvc.perform(post("/api/ai/assistant/sessions/7/saved-assets")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sourceTurnId\":1,\"kind\":\"NOTEBOOK\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(AssistantFeatureRegistry.FEATURE_DISABLED_CODE)))
            .andExpect(jsonPath("$.msg", is("AI_ASSISTANT_FEATURE_DISABLED:save")));

        verify(assistantSessionService).createSession(eq(1L), any());
        verify(assistantSessionService).updateSession(eq(1L), eq(7L), any());
        verify(assistantSavedAssetService, never()).save(any(), any(), any(), any());
    }

    @Test
    void mockChatStillRejectsCourseWhenStudentIsNotEnrolled() throws Exception {
        mockMvc.perform(post("/api/ai/assistant/chat")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":2,\"message\":\"Help me\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(403)))
            .andExpect(jsonPath("$.msg", is("未报名该课程")));

        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(2L), any(), any());
    }

    @Test
    void groundedAnswerRejectsEmptyInvalidAndFallbackOnlyEvidenceBeforeModelCall() throws Exception {
        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Give me a grounded answer\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(GroundedAnswerController.GROUNDED_ANSWER_CONTRACT_ERROR_CODE)))
            .andExpect(jsonPath("$.msg", is(GroundedAnswerController.INSUFFICIENT_EVIDENCE_ERROR)))
            .andExpect(jsonPath("$.data.errorCode", is(GroundedAnswerController.INSUFFICIENT_EVIDENCE_ERROR)))
            .andExpect(jsonPath("$.data.fields[0]", is("evidence")));

        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Grounded with invalid evidence\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(GroundedAnswerController.GROUNDED_ANSWER_CONTRACT_ERROR_CODE)))
            .andExpect(jsonPath("$.msg", is(GroundedAnswerController.INSUFFICIENT_EVIDENCE_ERROR)))
            .andExpect(jsonPath("$.data.errorCode", is(GroundedAnswerController.INSUFFICIENT_EVIDENCE_ERROR)))
            .andExpect(jsonPath("$.data.fields[0]", is("evidence")));

        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Fallback only evidence\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(GroundedAnswerController.GROUNDED_ANSWER_CONTRACT_ERROR_CODE)))
            .andExpect(jsonPath("$.msg", is(GroundedAnswerController.INSUFFICIENT_EVIDENCE_ERROR)))
            .andExpect(jsonPath("$.data.errorCode", is(GroundedAnswerController.INSUFFICIENT_EVIDENCE_ERROR)))
            .andExpect(jsonPath("$.data.fields[0]", is("evidence")));

        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Give me a grounded answer"), any());
        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Grounded with invalid evidence"), any());
        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Fallback only evidence"), any());
        verify(aiService, never()).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Give me a grounded answer"), anyList(), any());
        verify(aiService, never()).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Grounded with invalid evidence"), anyList(), any());
        verify(aiService, never()).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Fallback only evidence"), anyList(), any());
    }

    @Test
    void groundedFallbackRejectsUnsupportedInputsBeforeAnswerGeneration() throws Exception {
        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Use ref\",\"refs\":[{\"type\":\"resource\",\"id\":1}]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(GroundedAnswerController.GROUNDED_ANSWER_CONTRACT_ERROR_CODE)))
            .andExpect(jsonPath("$.msg", is(GroundedAnswerController.UNSUPPORTED_INPUT_ERROR)))
            .andExpect(jsonPath("$.data.errorCode", is(GroundedAnswerController.UNSUPPORTED_INPUT_ERROR)))
            .andExpect(jsonPath("$.data.fields[0]", is("refs")));

        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Save this\",\"save\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(GroundedAnswerController.GROUNDED_ANSWER_CONTRACT_ERROR_CODE)))
            .andExpect(jsonPath("$.msg", is(GroundedAnswerController.UNSUPPORTED_INPUT_ERROR)))
            .andExpect(jsonPath("$.data.errorCode", is(GroundedAnswerController.UNSUPPORTED_INPUT_ERROR)))
            .andExpect(jsonPath("$.data.fields[0]", is("save")));

        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Use upload\",\"attachments\":[{\"name\":\"a.pdf\"}]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(GroundedAnswerController.GROUNDED_ANSWER_CONTRACT_ERROR_CODE)))
            .andExpect(jsonPath("$.msg", is(GroundedAnswerController.UNSUPPORTED_INPUT_ERROR)))
            .andExpect(jsonPath("$.data.errorCode", is(GroundedAnswerController.UNSUPPORTED_INPUT_ERROR)))
            .andExpect(jsonPath("$.data.fields[0]", is("attachments")));

        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Use ref"), any());
        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Save this"), any());
        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Use upload"), any());
        verify(aiService, never()).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Use ref"), anyList(), any());
        verify(aiService, never()).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Save this"), anyList(), any());
        verify(aiService, never()).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Use upload"), anyList(), any());
        verify(evidenceChainService, never()).collectCourseEvidence(any(), any(), any());
    }

    @Test
    void groundedFallbackAllowsAnswerWhenEvidenceExistsAndStillRejectsSessionWrites() throws Exception {
        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Grounded with evidence\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.answer", is("Grounded answer")))
            .andExpect(jsonPath("$.data.evidence.length()", is(1)))
            .andExpect(jsonPath("$.data.evidence[0].type", is("rag_chunk")))
            .andExpect(jsonPath("$.data.evidence[0].sourceId", is(10)))
            .andExpect(jsonPath("$.data.evidence[0].title", is("资料 A")))
            .andExpect(jsonPath("$.data.evidence[0].snippet", is("证据片段")))
            .andExpect(jsonPath("$.data.memorySuggestions.length()", is(0)));
        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Grounded with evidence"), any());
        verify(aiService).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Grounded with evidence"), anyList(), any());

        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Grounded with explicit valid evidence\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.answer", is("Grounded answer")))
            .andExpect(jsonPath("$.data.evidence.length()", is(1)))
            .andExpect(jsonPath("$.data.evidence[0].type", is("course_resource")))
            .andExpect(jsonPath("$.data.evidence[0].sourceId", is(12)))
            .andExpect(jsonPath("$.data.evidence[0].title", is("显式有效资料")))
            .andExpect(jsonPath("$.data.evidence[0].snippet", is("精确证据")));
        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(1L), eq("Grounded with explicit valid evidence"), any());
        verify(aiService).groundedAssistantChatWithEvidence(eq(1L), eq(1L), eq("Grounded with explicit valid evidence"), anyList(), any());

        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":1,\"message\":\"Use session\",\"sessionId\":1}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(AssistantFeatureRegistry.FEATURE_DISABLED_CODE)))
            .andExpect(jsonPath("$.msg", is("AI_ASSISTANT_FEATURE_DISABLED:workspace")));
    }

    @Test
    void mockGroundedAnswerStillRejectsCourseWhenStudentIsNotEnrolled() throws Exception {
        mockMvc.perform(post("/api/ai/assistant/grounded-answer")
                .principal(student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseId\":2,\"message\":\"Give me a grounded answer\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(403)))
            .andExpect(jsonPath("$.msg", is("未报名该课程")));

        verify(aiService, never()).assistantChatWithSources(eq(1L), eq(2L), any(), any());
        verify(aiService, never()).groundedAssistantChatWithEvidence(eq(1L), eq(2L), any(), anyList(), any());
    }

    private AssistantFeatureRegistry disabledRegistry() {
        AssistantFeatureRegistry registry = new AssistantFeatureRegistry();
        registry.setWorkspace(false);
        registry.setContext(false);
        registry.setActivity(false);
        registry.setSave(false);
        AssistantFeatureRegistry.Memory memory = new AssistantFeatureRegistry.Memory();
        memory.setEnabled(false);
        memory.setSuggestions(false);
        memory.setApplication(false);
        registry.setMemory(memory);
        return registry;
    }

    private AssistantFeatureRegistry saveDisabledWorkspaceEnabledRegistry() {
        AssistantFeatureRegistry registry = new AssistantFeatureRegistry();
        registry.setWorkspace(true);
        registry.setContext(false);
        registry.setActivity(false);
        registry.setSave(false);
        AssistantFeatureRegistry.Memory memory = new AssistantFeatureRegistry.Memory();
        memory.setEnabled(false);
        memory.setSuggestions(false);
        memory.setApplication(false);
        registry.setMemory(memory);
        return registry;
    }

    private Course course(Long id) {
        Course course = new Course();
        course.setId(id);
        course.setTitle("Course " + id);
        return course;
    }

    private <T> ObjectProvider<T> objectProvider(T instance) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(Object... args) {
                return instance;
            }

            @Override
            public T getIfAvailable() {
                return instance;
            }

            @Override
            public T getIfUnique() {
                return instance;
            }

            @Override
            public T getObject() {
                return instance;
            }
        };
    }
}
