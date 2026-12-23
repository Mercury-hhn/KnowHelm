package com.example.learning.ai;

import com.example.learning.modules.recommend.model.CourseSummary;
import com.example.learning.modules.admin.service.AdminSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

import java.util.List;
import java.util.Map;

/**
 * AI 服务门面：保持原有公开接口不变，内部委托给各专项子服务处理，
 * 确保已有调用方（Controller、其他 Service）无需修改。
 */
@Slf4j
@Service
public class AiService {

    private final AiModelInvoker invoker;
    private final AiChatSubService chatSubService;
    private final AiGradingSubService gradingSubService;
    private final AiQuizSubService quizSubService;
    private final AiRerankSubService rerankSubService;
    private final AdminSettingsService adminSettingsService;

    public AiService(AiModelInvoker invoker,
                     AiChatSubService chatSubService,
                     AiGradingSubService gradingSubService,
                     AiQuizSubService quizSubService,
                     AiRerankSubService rerankSubService,
                     AdminSettingsService adminSettingsService) {
        this.invoker = invoker;
        this.chatSubService = chatSubService;
        this.gradingSubService = gradingSubService;
        this.quizSubService = quizSubService;
        this.rerankSubService = rerankSubService;
        this.adminSettingsService = adminSettingsService;
    }

    /**
     * 应用及数据库迁移就绪后探测模型；管理开关关闭或 Mock 模式下不发起探测。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void checkConnectivity() {
        if (invoker.isMock()) {
            log.info("[AI] Mock mode enabled, skip connectivity probe.");
            return;
        }
        if (invoker.getChatModel() == null) {
            log.warn("[AI] Mock mode disabled but ChatModel bean missing; configure Spring AI before enabling production mode.");
            return;
        }
        try {
            if (!adminSettingsService.isAiEnabled()) {
                log.info("[AI] AI features disabled by administrator, skip connectivity probe.");
                return;
            }
            String echo = invoker.callWithTimeout(() ->
                invoker.getChatModel().call(new Prompt(List.of(new UserMessage("ping"))))
                    .getResult()
                    .getOutput()
                    .getText());
            log.info("[AI] Connectivity check succeeded, echoLength={}", echo == null ? 0 : echo.length());
        } catch (Exception ex) {
            log.warn("[AI] Connectivity check failed: {}", ex.getMessage());
        }
    }

    /**
     * 作业自动评分：根据评分标准与提交内容调用模型返回分数、评语，Mock 模式下返回固定结果以便联调。
     */
    public GradeResult grade(String content, String rubric, int maxScore) {
        adminSettingsService.requireAiEnabled();
        return gradingSubService.grade(content, rubric, maxScore);
    }

    /**
     * 学习助手对话：拼接课程背景与 AI 助手人设，结合历史上下文向模型提问并返回回答文本。
     */
    public String assistantChat(Long courseId, String message, List<Map<String, String>> history) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChat(courseId, message, history);
    }

    /**
     * 学习助手对话（带用户上下文）：用于启用 private 资料检索并避免缓存跨用户污染。
     */
    public String assistantChat(Long userId, Long courseId, String message, List<Map<String, String>> history) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChat(userId, courseId, message, history);
    }

    /**
     * 学习助手对话（含RAG来源）：返回回答文本和知识来源列表。
     */
    public AiController.AssistantChatResponse assistantChatWithSources(Long courseId, String message, List<Map<String, String>> history) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChatWithSources(courseId, message, history);
    }

    /**
     * 学习助手对话（含RAG来源，带用户上下文）。
     */
    public AiController.AssistantChatResponse assistantChatWithSources(Long userId, Long courseId, String message, List<Map<String, String>> history) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChatWithSources(userId, courseId, message, history);
    }

    /**
     * 学习助手对话（含可审计的会话/轮次引用）。
     */
    public AiController.AssistantChatResponse assistantChatWithSources(Long userId,
                                                                        Long courseId,
                                                                        String message,
                                                                        List<Map<String, String>> history,
                                                                        Long sessionId,
                                                                        String turnId) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChatWithSources(userId, courseId, message, history, sessionId, turnId);
    }

    public AiController.AssistantChatResponse assistantChatWithSources(Long userId,
                                                                        Long courseId,
                                                                        String message,
                                                                        List<Map<String, String>> history,
                                                                        AssistantReferenceResolverService.ResolvedContext extraContext) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChatWithSources(userId, courseId, message, history, extraContext);
    }

    public AiController.AssistantChatResponse assistantChatWithSourcesWithoutSuggestions(
            Long userId,
            Long courseId,
            String message,
            List<Map<String, String>> history,
            Long sessionId,
            String turnId) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChatWithSourcesWithoutSuggestions(
            userId, courseId, message, history, sessionId, turnId);
    }

    public AiController.AssistantChatResponse assistantChatWithSourcesWithoutSuggestions(
            Long userId,
            Long courseId,
            String message,
            List<Map<String, String>> history,
            Long sessionId,
            String turnId,
            AssistantReferenceResolverService.ResolvedContext extraContext) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.assistantChatWithSourcesWithoutSuggestions(
            userId, courseId, message, history, sessionId, turnId, extraContext);
    }

    public AiController.AssistantChatResponse streamAssistantChat(
            Long userId,
            Long courseId,
            String message,
            List<Map<String, String>> history,
            Long sessionId,
            String turnId,
            AssistantReferenceResolverService.ResolvedContext extraContext,
            java.util.function.Consumer<String> onDelta,
            java.util.function.Consumer<List<EvidenceItem>> onEvidence,
            java.util.function.BooleanSupplier answerNowSignal,
            java.util.function.BooleanSupplier stopSignal) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.streamAssistantChat(
            userId, courseId, message, history, sessionId, turnId, extraContext,
            onDelta, onEvidence, answerNowSignal, stopSignal);
    }

    /**
     * 严格循证回答：只允许使用调用方已经鉴权和筛选过的强证据，不再加载普通 RAG、记忆上下文或缓存。
     */
    public AiController.AssistantChatResponse groundedAssistantChatWithEvidence(
            Long userId,
            Long courseId,
            String message,
            List<EvidenceItem> strongEvidence,
            List<Map<String, String>> history) {
        adminSettingsService.requireAiEnabled();
        return chatSubService.groundedAssistantChatWithEvidence(userId, courseId, message, strongEvidence, history);
    }

    public List<AiController.AssistantMemoryView> createMemorySuggestions(Long userId,
                                                                          Long courseId,
                                                                          String message,
                                                                          Long sessionId,
                                                                          String turnId) {
        return chatSubService.createMemorySuggestions(userId, courseId, message, sessionId, turnId);
    }

    /**
     * 基于 Spring AI 执行课程重排：结合画像与候选元数据构造提示词，调用模型获得得分/理由，
     * 若链路不可用则退化为基础排序并记录重排指标，确保推荐体验稳定。
     */
    public List<CourseSummary> rerank(Long userId, String scene, List<CourseSummary> candidates) {
        adminSettingsService.requireAiEnabled();
        return rerankSubService.rerank(userId, scene, candidates);
    }

    /**
     * 根据章节上下文生成练习题列表：无模型时返回 Mock 数据，真实环境则调用大模型生成结构化题目。
     */
    public List<Map<String, Object>> generateQuiz(Long sectionId, List<String> types, int count) {
        adminSettingsService.requireAiEnabled();
        return quizSubService.generateQuiz(sectionId, types, count);
    }

    /**
     * 增强版题目生成：支持难度分级和自动验证。
     */
    public AiController.QuizGenerateResponse generateQuizEnhanced(
            Long sectionId,
            List<String> types,
            int count,
            String difficulty,
            boolean autoValidate) {
        return generateQuizEnhanced(sectionId, types, count, difficulty, autoValidate, false);
    }

    /**
     * 增强版题目生成：支持难度分级、自动验证与讲义配图关联。
     */
    public AiController.QuizGenerateResponse generateQuizEnhanced(
            Long sectionId,
            List<String> types,
            int count,
            String difficulty,
            boolean autoValidate,
            boolean includeFigures) {
        adminSettingsService.requireAiEnabled();
        return quizSubService.generateQuizEnhanced(sectionId, types, count, difficulty, autoValidate, includeFigures);
    }

    /**
     * 验证单道题目的答案正确性。
     */
    public AiController.QuizValidateResponse validateQuizQuestion(AiController.QuizValidateRequest question) {
        adminSettingsService.requireAiEnabled();
        return quizSubService.validateQuizQuestion(question);
    }

    /**
     * Mimic Mode: 从PDF试卷提取题目风格并生成相似题目。
     */
    public AiController.QuizGenerateResponse mimicExamQuestions(
            org.springframework.web.multipart.MultipartFile file,
            int count,
            Long courseId) {
        adminSettingsService.requireAiEnabled();
        return quizSubService.mimicExamQuestions(file, count, courseId);
    }

    /**
     * 成绩结果封装。
     */
    public record GradeResult(int score, String comment) {
    }
}
