package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.analytics.service.AiRerankMetricService;
import com.example.learning.modules.course.mapper.CourseAiProfileMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.rag.RagService;
import com.example.learning.modules.recommend.model.CourseSummary;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiServiceTest {

    private AiModelInvoker invoker;

    @AfterEach
    void tearDown() {
        if (invoker != null) {
            invoker.shutdown();
        }
    }

    /**
     * 构建完整的 AiService 门面及其所有子服务，方便测试复用。
     */
    private AiService buildService(ChatModel chatModel, boolean mock, long timeout, int historyMax,
                                   AiRerankMetricService metricService, UserService userService,
                                   boolean rerankEnabled, int grayPercent, int maxCandidates) {
        return buildService(chatModel, mock, timeout, historyMax, metricService, userService,
            rerankEnabled, grayPercent, maxCandidates, null);
    }

    private AiService buildService(ChatModel chatModel, boolean mock, long timeout, int historyMax,
                                   AiRerankMetricService metricService, UserService userService,
                                   boolean rerankEnabled, int grayPercent, int maxCandidates,
                                   AssistantMemoryService assistantMemoryService) {
        return buildService(chatModel, mock, timeout, historyMax, metricService, userService,
            rerankEnabled, grayPercent, maxCandidates, assistantMemoryService, null, false);
    }

    private AiService buildService(ChatModel chatModel, boolean mock, long timeout, int historyMax,
                                   AiRerankMetricService metricService, UserService userService,
                                   boolean rerankEnabled, int grayPercent, int maxCandidates,
                                   AssistantMemoryService assistantMemoryService,
                                   RagService ragService,
                                   boolean ragSearchEnabled) {
        invoker = new AiModelInvoker(objectProvider(chatModel), mock, timeout, mock(AdminSettingsService.class));
        AiChatSubService chatSub = new AiChatSubService(invoker, historyMax,
            objectProvider((CourseMapper) null), objectProvider((SectionMapper) null),
            objectProvider((CourseAiProfileMapper) null),
            objectProvider((EvidenceChainService) null),
            objectProvider(ragService),
            objectProvider(assistantMemoryService), ragSearchEnabled, 3);
        AiGradingSubService gradingSub = new AiGradingSubService(invoker);
        AiQuizSubService quizSub = new AiQuizSubService(invoker, chatSub, objectProvider((EvidenceChainService) null));
        AiRerankSubService rerankSub = new AiRerankSubService(invoker, null,
            metricService, userService, rerankEnabled, grayPercent, maxCandidates);
        return new AiService(invoker, chatSub, gradingSub, quizSub, rerankSub, mock(AdminSettingsService.class));
    }

    @Test
    void mockAssistantChatReturnsPlaceholder() {
        AiService service = buildService(null, true, 2000, 5,
            null, null, true, 100, 8);
        assertThat(service.assistantChat(1L, "测试问题", List.of())).contains("Mock");
    }

    @Test
    void mockGradeReturnsDeterministicResult() {
        AiService service = buildService(null, true, 2000, 5,
            null, null, true, 100, 8);
        AiService.GradeResult result = service.grade("答案", "评分标准", 100);
        assertThat(result.score()).isBetween(1, 100);
        assertThat(result.comment()).contains("Mock");
    }

    @Test
    void mockQuizReturnsMockQuestions() {
        AiService service = buildService(null, true, 2000, 5,
            null, null, true, 100, 8);
        List<Map<String, Object>> quiz = service.generateQuiz(1L, List.of("choice"), 2);
        assertThat(quiz).hasSize(2);
        assertThat(quiz.get(0).get("stem").toString()).contains("Mock题目");
    }

    @Test
    void realModelTrimsHistoryAndReturnsResponse() {
        CapturingChatModel model = new CapturingChatModel("AI response");
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8);
        List<Map<String, String>> history = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Map<String, String> item = new HashMap<>();
            item.put("role", i % 2 == 0 ? "user" : "ai");
            item.put("text", "msg" + i);
            history.add(item);
        }

        String answer = service.assistantChat(99L, "请帮我复习", history);
        assertThat(answer).isEqualTo("AI response");

        List<Message> messages = model.getLastPrompt().getInstructions();
        assertThat(messages).hasSize(1 /* system */ + 3 /* trimmed history */ + 1 /* latest question */);
    }

    @Test
    void chatWithSourcesExposesMemorySuggestionsWhenChatTurnQualifies() {
        CapturingChatModel model = new CapturingChatModel("AI response");
        AssistantMemoryService memoryService = org.mockito.Mockito.mock(AssistantMemoryService.class);
        AiController.AssistantMemoryView suggestion = new AiController.AssistantMemoryView(
            1L, 100L, "course", "suggestion", "请记住：以后先给例题",
            11L, null, "turn-1", 0, null, null, null, null);
        org.mockito.Mockito.when(memoryService.suggestFromChatTurn(
                7L, 100L, "请记住：以后先给例题", 11L, "turn-1"))
            .thenReturn(List.of(suggestion));
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8, memoryService);

        AiController.AssistantChatResponse response = service.assistantChatWithSources(
            7L, 100L, "请记住：以后先给例题", List.of(), 11L, "turn-1");

        assertThat(response.answer()).isEqualTo("AI response");
        assertThat(response.memorySuggestions()).containsExactly(suggestion);
    }

    @Test
    void memorySuggestionFailureDoesNotFailSuccessfulChat() {
        CapturingChatModel model = new CapturingChatModel("AI response");
        AssistantMemoryService memoryService = org.mockito.Mockito.mock(AssistantMemoryService.class);
        org.mockito.Mockito.when(memoryService.suggestFromChatTurn(
                7L, 100L, "请记住：以后先给例题", 11L, "turn-1"))
            .thenThrow(new BizException(400, "bad memory"));
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8, memoryService);

        AiController.AssistantChatResponse response = service.assistantChatWithSources(
            7L, 100L, "请记住：以后先给例题", List.of(), 11L, "turn-1");

        assertThat(response.answer()).isEqualTo("AI response");
        assertThat(response.memorySuggestions()).isEmpty();
    }

    @Test
    void memorySuggestionUnexpectedFailurePropagatesAfterSuccessfulChat() {
        CapturingChatModel model = new CapturingChatModel("AI response");
        AssistantMemoryService memoryService = org.mockito.Mockito.mock(AssistantMemoryService.class);
        org.mockito.Mockito.when(memoryService.suggestFromChatTurn(
                7L, 100L, "请记住：以后先给例题", 11L, "turn-1"))
            .thenThrow(new IllegalStateException("memory database write failed"));
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8, memoryService);

        assertThatThrownBy(() -> service.assistantChatWithSources(
            7L, 100L, "请记住：以后先给例题", List.of(), 11L, "turn-1"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("memory database write failed");
    }

    @Test
    void promptMemoryUnexpectedFailurePropagatesBeforeModelCall() {
        CapturingChatModel model = new CapturingChatModel("AI response");
        AssistantMemoryService memoryService = org.mockito.Mockito.mock(AssistantMemoryService.class);
        org.mockito.Mockito.when(memoryService.buildPromptContext(7L, 100L, 11L, "turn-1"))
            .thenThrow(new IllegalStateException("memory database read failed"));
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8, memoryService);

        assertThatThrownBy(() -> service.assistantChatWithSources(
            7L, 100L, "请结合我的记忆回答", List.of(), 11L, "turn-1"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("memory database read failed");
        assertThat(model.getLastPrompt()).isNull();
    }

    @Test
    void noUserAssistantRagSearchesExcludePrivateChunks() {
        CapturingChatModel model = new CapturingChatModel("AI response");
        RagService ragService = mock(RagService.class);
        when(ragService.searchWithoutPrivate("请解释监督学习", 100L, null, 3))
            .thenReturn(List.of());
        when(ragService.searchEnhancedWithoutPrivate("请解释监督学习", 100L, null, 3, 1.5, true))
            .thenReturn(List.of());
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8, null, ragService, true);

        AiController.AssistantChatResponse response = service.assistantChatWithSources(
            100L, "请解释监督学习", List.of());

        assertThat(response.answer()).isEqualTo("AI response");
        verify(ragService).searchWithoutPrivate("请解释监督学习", 100L, null, 3);
        verify(ragService).searchEnhancedWithoutPrivate("请解释监督学习", 100L, null, 3, 1.5, true);
        verify(ragService, never()).search("请解释监督学习", 100L, null, null, 3);
        verify(ragService, never()).searchEnhanced("请解释监督学习", 100L, null, null, 3, 1.5, true);
    }

    @Test
    void groundedChatUsesSelectedEvidenceAsOnlyModelContext() {
        CapturingChatModel model = new CapturingChatModel("Grounded model response");
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8);
        EvidenceItem selected = new EvidenceItem(
            "rag_chunk", 10L, "资料 A", "二叉树的中序遍历先访问左子树、根节点、右子树。",
            "resource", 100L, 20L, 30L, null, true, null
        );

        AiController.AssistantChatResponse response = service.groundedAssistantChatWithEvidence(
            7L,
            100L,
            "中序遍历是什么？",
            List.of(selected),
            List.of(Map.of("role", "user", "text", "历史里提到过图遍历"))
        );

        assertThat(response.answer()).isEqualTo("Grounded model response");
        assertThat(response.sources()).isEmpty();
        assertThat(response.evidence()).containsExactly(selected);
        assertThat(response.memorySuggestions()).isEmpty();

        String promptText = model.getLastPrompt().getInstructions().stream()
            .map(message -> message instanceof UserMessage userMessage ? userMessage.getText() : message.toString())
            .collect(java.util.stream.Collectors.joining("\n"));
        assertThat(promptText)
            .contains("授权强证据")
            .contains("[E1]")
            .contains("type=rag_chunk")
            .contains("sourceId=10")
            .contains("title=资料 A")
            .contains("source=resource")
            .contains("courseId=100")
            .contains("sectionId=20")
            .contains("resourceId=30")
            .contains("二叉树的中序遍历先访问左子树、根节点、右子树。")
            .contains("历史消息（仅用于理解追问，不可作为事实依据）");
        assertThat(promptText)
            .doesNotContain("课程概览")
            .doesNotContain("相关资料片段")
            .doesNotContain("AI 学习助手回复");
    }

    @Test
    void timeoutThrowsBizException() {
        CapturingChatModel model = new CapturingChatModel("slow response", 50);
        AiService service = buildService(model, false, 10, 2,
            null, null, true, 100, 8);

        assertThatThrownBy(() -> {
            try {
                service.assistantChat(1L, "Q", List.of());
            } catch (BizException ex) {
                System.err.println("[TEST] 捕获 BizException: " + ex.getMessage());
                throw ex;
            }
        })
            .isInstanceOf(BizException.class)
            .hasMessageContaining("超时");
    }

    @Test
    void providerAuthFailureReturnsActionableMessage() {
        CapturingChatModel model = new CapturingChatModel(new RuntimeException("cannot retry due to server authentication, in streaming mode"));
        AiService service = buildService(model, false, 2000, 3,
            null, null, true, 100, 8);

        assertThatThrownBy(() -> service.assistantChat(1L, "测试", List.of()))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("AI 提供方鉴权失败");
    }

    @Test
    void mockRerankFallsBackToBaseScore() {
        AiService service = buildService(null, true, 2000, 5,
            null, null, true, 100, 8);
        CourseSummary candidate = new CourseSummary(
            1L, "Course X", "Mock description", null, "tag1", 10, 20, null, false,
            0.6, null, null, List.of("tag1"));

        List<CourseSummary> result = service.rerank(5L, "recommend:test", List.of(candidate));

        assertThat(result).hasSize(1);
        CourseSummary reranked = result.get(0);
        assertThat(reranked.aiScore()).isEqualTo(0.6);
        assertThat(reranked.aiReason()).isNotBlank();
    }

    @Test
    void rerankAppliesAiOrdering() {
        CapturingChatModel model = new CapturingChatModel("[{\"id\":2,\"score\":0.92,\"reason\":\"更符合兴趣\"}]");
        AiService service = buildService(model, false, 2000, 5,
            null, null, true, 100, 8);
        CourseSummary first = new CourseSummary(
            1L, "Course A", "基础课程", null, "java", 8, 50, null, false,
            0.8, null, null, List.of("java"));
        CourseSummary second = new CourseSummary(
            2L, "Course B", "进阶课程", null, "go", 12, 35, null, false,
            0.7, null, null, List.of("go"));

        List<CourseSummary> result = service.rerank(42L, "recommend:home:personal", List.of(first, second));

        assertThat(result).extracting(CourseSummary::id).containsExactly(2L, 1L);
        assertThat(result.get(0).aiScore()).isEqualTo(0.92);
        assertThat(result.get(0).aiReason()).contains("兴趣");
    }

    @Test
    void rerankRecordsMetricsWhenOrderChanges() {
        CapturingChatModel model = new CapturingChatModel("[{\"id\":2,\"score\":0.95,\"reason\":\"更符合兴趣说\"}]");
        RecordingMetricService metricService = new RecordingMetricService();
        User teacher = new User();
        teacher.setId(7L);
        teacher.setRole("TEACHER");
        StubUserService userService = new StubUserService(teacher);

        AiService service = buildService(model, false, 2000, 5,
            metricService, userService, true, 100, 8);

        CourseSummary first = new CourseSummary(
            1L, "Course A", "基础课程", null, "java", 8, 50, null, false,
            0.8, null, null, List.of("java"));
        CourseSummary second = new CourseSummary(
            2L, "Course B", "进阶课程", null, "go", 12, 35, null, false,
            0.7, null, null, List.of("go"));

        List<CourseSummary> result = service.rerank(7L, "teach:assignments:pending", List.of(first, second));

        assertThat(result).extracting(CourseSummary::id).containsExactly(2L, 1L);
        assertThat(metricService.lastRecord)
            .isNotNull()
            .extracting(Record::teacherId, Record::scene, Record::status, Record::adopted, Record::candidateCount, Record::returnedCount)
            .containsExactly(7L, "teach:assignments:pending", "success", true, 2, 2);
    }

    @Test
    void generateQuizNormalizesOptionsByType() {
        String payload = """
            [
              {"stem":"问答题","type":"text","options":["A","B"],"answer":"答案"},
              {"stem":"选择题","type":"choice","options":["A","B"],"answer":"A"}
            ]
            """;
        CapturingChatModel model = new CapturingChatModel(payload);

        AiService service = buildService(model, false, 2000, 5,
            null, null, true, 100, 8);

        List<Map<String, Object>> quiz = service.generateQuiz(1L, List.of("text", "choice"), 2);

        assertThat(quiz).hasSize(2);
        assertThat(quiz.get(0).get("type")).isEqualTo("text");
        assertThat(quiz.get(0).get("options")).isInstanceOf(List.class);
        assertThat((List<?>) quiz.get(0).get("options")).isEmpty();
        assertThat(quiz.get(1).get("type")).isEqualTo("choice");
        assertThat(quiz.get(1).get("options")).isInstanceOf(List.class);
        @SuppressWarnings("unchecked")
        List<String> choiceOptions = (List<String>) quiz.get(1).get("options");
        assertThat(choiceOptions).containsExactly("A", "B");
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

    private static class CapturingChatModel implements ChatModel {

        private final String response;
        private final long sleepMillis;
        private final RuntimeException failure;
        private Prompt lastPrompt;

        private CapturingChatModel(String response) {
            this(response, 0, null);
        }

        private CapturingChatModel(RuntimeException failure) {
            this(null, 0, failure);
        }

        private CapturingChatModel(String response, long sleepMillis) {
            this(response, sleepMillis, null);
        }

        private CapturingChatModel(String response, long sleepMillis, RuntimeException failure) {
            this.response = response;
            this.sleepMillis = sleepMillis;
            this.failure = failure;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            this.lastPrompt = prompt;
            if (failure != null) {
                throw failure;
            }
            if (sleepMillis > 0) {
                try {
                    Thread.sleep(sleepMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(response))));
        }

        @Override
        public ChatOptions getDefaultOptions() {
            return null;
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.empty();
        }

        public Prompt getLastPrompt() {
            return lastPrompt;
        }
    }

    private static class RecordingMetricService extends AiRerankMetricService {

        private Record lastRecord;

        RecordingMetricService() {
            super(null);
        }

        @Override
        public void recordMetric(Long teacherId, String scene, String status, boolean adopted, int candidateCount, int returnedCount) {
            this.lastRecord = new Record(teacherId, scene, status, adopted, candidateCount, returnedCount);
        }
    }

    private record Record(Long teacherId, String scene, String status, boolean adopted, int candidateCount, int returnedCount) {
    }

    private static class StubUserService extends UserService {

        private final Map<Long, User> store = new HashMap<>();

        StubUserService(User user) {
            super(null, null, null);
            if (user != null && user.getId() != null) {
                store.put(user.getId(), user);
            }
        }

        @Override
        public java.util.Optional<User> findById(Long id) {
            return java.util.Optional.ofNullable(store.get(id));
        }
    }
}
