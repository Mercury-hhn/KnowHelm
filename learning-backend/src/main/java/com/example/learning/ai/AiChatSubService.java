package com.example.learning.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.CourseAiProfile;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseAiProfileMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.rag.RagService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 聊天子服务：负责学习助手对话、课程上下文构建、AI 人设管理以及 RAG 检索增强。
 */
@Slf4j
@Service
public class AiChatSubService {

    private final AiModelInvoker invoker;
    private final int historyMax;
    private final ObjectProvider<CourseMapper> courseMapperProvider;
    private final ObjectProvider<SectionMapper> sectionMapperProvider;
    private final ObjectProvider<CourseAiProfileMapper> courseAiProfileMapperProvider;
    private final ObjectProvider<EvidenceChainService> evidenceChainServiceProvider;
    private final ObjectProvider<RagService> ragServiceProvider;
    private final ObjectProvider<AssistantMemoryService> assistantMemoryServiceProvider;
    private AiCacheService aiCacheService;
    private AssistantFeatureRegistry assistantFeatureRegistry;
    private boolean ragSearchEnabled = false;
    private int ragSearchTopK = 3;

    public AiChatSubService(AiModelInvoker invoker,
                            @Value("${ai.history-max:10}") int historyMax,
                            ObjectProvider<CourseMapper> courseMapperProvider,
                            ObjectProvider<SectionMapper> sectionMapperProvider,
                            ObjectProvider<CourseAiProfileMapper> courseAiProfileMapperProvider,
                            ObjectProvider<EvidenceChainService> evidenceChainServiceProvider,
                            ObjectProvider<RagService> ragServiceProvider,
                            ObjectProvider<AssistantMemoryService> assistantMemoryServiceProvider,
                            @Value("${rag.search.enabled:false}") boolean ragSearchEnabled,
                            @Value("${rag.search.top-k:3}") int ragSearchTopK) {
        this.invoker = invoker;
        this.historyMax = Math.max(historyMax, 1);
        this.courseMapperProvider = courseMapperProvider;
        this.sectionMapperProvider = sectionMapperProvider;
        this.courseAiProfileMapperProvider = courseAiProfileMapperProvider;
        this.evidenceChainServiceProvider = evidenceChainServiceProvider;
        this.ragServiceProvider = ragServiceProvider;
        this.assistantMemoryServiceProvider = assistantMemoryServiceProvider;
        this.ragSearchEnabled = ragSearchEnabled;
        this.ragSearchTopK = Math.max(1, ragSearchTopK);
    }

    @Autowired(required = false)
    public void setAiCacheService(AiCacheService aiCacheService) {
        this.aiCacheService = aiCacheService;
        if (aiCacheService != null) {
            log.info("[AI] Cache service injected");
        }
    }

    @Autowired(required = false)
    public void setAssistantFeatureRegistry(AssistantFeatureRegistry assistantFeatureRegistry) {
        this.assistantFeatureRegistry = assistantFeatureRegistry;
    }

    /**
     * 学习助手对话：拼接课程背景与 AI 助手人设，结合历史上下文向模型提问并返回回答文本。
     */
    public String assistantChat(Long courseId, String message, List<Map<String, String>> history) {
        return assistantChat(null, courseId, message, history);
    }

    /**
     * 学习助手对话（带用户上下文）：用于启用“仅自己可见”的资料检索，以及避免缓存跨用户污染。
     */
    public String assistantChat(Long userId, Long courseId, String message, List<Map<String, String>> history) {
        return assistantChat(userId, courseId, message, history, null, null);
    }

    public String assistantChat(Long userId,
                                Long courseId,
                                String message,
                                List<Map<String, String>> history,
                                Long sessionId,
                                String turnId) {
        return assistantChat(userId, courseId, message, history, sessionId, turnId, null);
    }

    public String assistantChat(Long userId,
                                Long courseId,
                                String message,
                                List<Map<String, String>> history,
                                Long sessionId,
                                String turnId,
                                AssistantReferenceResolverService.ResolvedContext extraContext) {
        // P1-08: 优先校验全局 AI 开关，防止缓存命中或 Mock 模式绕过管理员禁用开关
        invoker.ensureCapability("AI 学习助手");
        boolean hasExtraContext = extraContext != null && extraContext.hasContent();
        // Memory can change between distinct turns. The answer cache has no memory revision,
        // so memory-aware requests must build the current prompt and record its usage.
        boolean memoryAware = !invoker.isMock() && userId != null
            && assistantMemoryServiceProvider.getIfAvailable() != null
            && (assistantFeatureRegistry == null || assistantFeatureRegistry.isMemoryApplicationEnabled());
        boolean canUseCache = aiCacheService != null && !memoryAware && !hasExtraContext
            && (history == null || history.isEmpty());
        if (canUseCache) {
            String cached = aiCacheService.get("assistant", courseId, userId, message);
            if (cached != null) {
                log.debug("[AI] assistant cache hit | courseId={}", courseId);
                return cached;
            }
        }

        if (invoker.isMock()) {
            String reply = buildMockAssistantReply(courseId, message, history);
            if (hasExtraContext) {
                reply = "【伴读与引用上下文已挂载】\n" + reply;
            }
            if (canUseCache) {
                aiCacheService.put("assistant", courseId, userId, message, reply);
            }
            return reply;
        }
        List<Message> messages = new ArrayList<>();
        CourseAiProfile profile = fetchAiProfile(courseId);
        messages.add(new SystemMessage(buildAssistantSystemPrompt(profile)));
        List<Map<String, String>> normalizedHistory = normalizeHistory(history);
        for (Map<String, String> item : normalizedHistory) {
            String role = item.getOrDefault("role", "user");
            String text = item.getOrDefault("text", "");
            if ("ai".equalsIgnoreCase(role) || "assistant".equalsIgnoreCase(role)) {
                messages.add(new AssistantMessage(text));
            } else {
                messages.add(new UserMessage(text));
            }
        }

        StringBuilder prompt = new StringBuilder();
        String courseSummary = buildCourseContext(courseId);
        if (!courseSummary.isBlank()) {
            prompt.append(courseSummary).append("\n\n");
        }
        appendProfileContext(prompt, profile);
        String memoryContext = loadMemoryContext(userId, courseId, sessionId, turnId);
        if (!memoryContext.isBlank()) {
            prompt.append(memoryContext).append("\n\n");
        }
        if (hasExtraContext && StringUtils.hasText(extraContext.promptBlock())) {
            prompt.append(extraContext.promptBlock()).append("\n\n");
        }
        String ragContext = loadRagContext(courseId, null, userId, message);
        if (!ragContext.isBlank()) {
            prompt.append("相关资料片段：").append(ragContext).append("\n\n");
        }
        prompt.append("学生提问：").append(message);
        messages.add(new UserMessage(prompt.toString()));

        if (log.isInfoEnabled()) {
            log.info("[AI] assistant request | courseId={} | historyCount={} | questionLength={}",
                courseId, normalizedHistory.size(), textLength(message));
        }
        String reply = invoker.callWithTimeout(() ->
            invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
        if (log.isInfoEnabled()) {
            log.info("[AI] assistant response | courseId={} | answerLength={}", courseId, textLength(reply));
        }

        // 写入缓存
        if (canUseCache && reply != null) {
            aiCacheService.put("assistant", courseId, userId, message, reply);
        }

        return reply;
    }

    /**
     * 学习助手对话（含RAG来源）：返回回答文本和知识来源列表。
     */
    public AiController.AssistantChatResponse assistantChatWithSources(Long courseId, String message, List<Map<String, String>> history) {
        return assistantChatWithSources(null, courseId, message, history);
    }

    /**
     * 学习助手对话（含RAG来源，带用户上下文）：支持 private 资料来源。
     */
    public AiController.AssistantChatResponse assistantChatWithSources(Long userId, Long courseId, String message, List<Map<String, String>> history) {
        return assistantChatWithSources(userId, courseId, message, history, null, null);
    }

    public AiController.AssistantChatResponse assistantChatWithSources(Long userId,
                                                                        Long courseId,
                                                                        String message,
                                                                        List<Map<String, String>> history,
                                                                        Long sessionId,
                                                                        String turnId) {
        return assistantChatWithSourcesInternal(userId, courseId, message, history, sessionId, turnId, true, null);
    }

    public AiController.AssistantChatResponse assistantChatWithSources(Long userId,
                                                                        Long courseId,
                                                                        String message,
                                                                        List<Map<String, String>> history,
                                                                        AssistantReferenceResolverService.ResolvedContext extraContext) {
        return assistantChatWithSourcesInternal(userId, courseId, message, history, null, null, true, extraContext);
    }

    /**
     * Durable-turn path: generate the answer and evidence first. Memory suggestions are
     * deliberately evaluated only after the turn CAS has persisted, so a stopped request
     * cannot create a late suggestion side effect.
     */
    public AiController.AssistantChatResponse assistantChatWithSourcesWithoutSuggestions(
            Long userId,
            Long courseId,
            String message,
            List<Map<String, String>> history,
            Long sessionId,
            String turnId) {
        return assistantChatWithSourcesInternal(userId, courseId, message, history, sessionId, turnId, false, null);
    }

    public AiController.AssistantChatResponse assistantChatWithSourcesWithoutSuggestions(
            Long userId,
            Long courseId,
            String message,
            List<Map<String, String>> history,
            Long sessionId,
            String turnId,
            AssistantReferenceResolverService.ResolvedContext extraContext) {
        return assistantChatWithSourcesInternal(userId, courseId, message, history, sessionId, turnId, false, extraContext);
    }

    private AiController.AssistantChatResponse assistantChatWithSourcesInternal(Long userId,
                                                                                 Long courseId,
                                                                                 String message,
                                                                                 List<Map<String, String>> history,
                                                                                 Long sessionId,
                                                                                 String turnId,
                                                                                 boolean includeMemorySuggestions,
                                                                                 AssistantReferenceResolverService.ResolvedContext extraContext) {
        List<AiController.RagSource> sources = new ArrayList<>();
        List<EvidenceItem> evidence = new ArrayList<>();

        if (extraContext != null && extraContext.evidence() != null && !extraContext.evidence().isEmpty()) {
            evidence.addAll(extraContext.evidence());
        }

        // 获取RAG来源
        RagService ragService = ragServiceProvider.getIfAvailable();
        if (ragSearchEnabled && ragService != null) {
            try {
                var chunks = userId != null
                    ? ragService.searchCourseVisibleForStudent(message, courseId, userId, ragSearchTopK)
                    : ragService.searchWithoutPrivate(message, courseId, null, ragSearchTopK);
                for (var chunk : chunks) {
                    String sourceLabel = resolveSourceLabel(chunk.source(), chunk.meta());
                    sources.add(new AiController.RagSource(
                        sourceLabel,
                        invoker.preview(chunk.content()),
                        chunk.courseId()
                    ));
                }
            } catch (Exception ex) {
                log.warn("[AI][RAG] load sources failed | course={} | msg={}", courseId, ex.getMessage());
            }
        }

        EvidenceChainService evidenceChainService = evidenceChainServiceProvider.getIfAvailable();
        if (evidenceChainService != null) {
            List<EvidenceItem> collected = evidenceChainService.collectCourseEvidence(courseId, userId, message);
            if (collected != null && !collected.isEmpty()) {
                evidence.addAll(collected);
            }
        }

        // 获取回答
        String answer = assistantChat(userId, courseId, message, history, sessionId, turnId, extraContext);
        List<AiController.AssistantMemoryView> memorySuggestions =
            includeMemorySuggestions
                ? createMemorySuggestions(userId, courseId, message, sessionId, turnId)
                : List.of();

        return new AiController.AssistantChatResponse(answer, sources, evidence, memorySuggestions);
    }

    /**
     * 流式学习助手对话：支持分片实时回调、立即作答（跳过重度检索）与 finishReason 截断识别。
     */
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
        invoker.ensureCapability("AI 学习助手");
        List<AiController.RagSource> sources = new ArrayList<>();
        List<EvidenceItem> evidence = new ArrayList<>();
        if (extraContext != null && extraContext.evidence() != null && !extraContext.evidence().isEmpty()) {
            evidence.addAll(extraContext.evidence());
        }

        boolean skipDeepSearch = answerNowSignal != null && answerNowSignal.getAsBoolean();
        if (!skipDeepSearch) {
            RagService ragService = ragServiceProvider.getIfAvailable();
            if (ragSearchEnabled && ragService != null) {
                try {
                    var chunks = userId != null
                        ? ragService.searchCourseVisibleForStudent(message, courseId, userId, ragSearchTopK)
                        : ragService.searchWithoutPrivate(message, courseId, null, ragSearchTopK);
                    for (var chunk : chunks) {
                        String sourceLabel = resolveSourceLabel(chunk.source(), chunk.meta());
                        sources.add(new AiController.RagSource(
                            sourceLabel,
                            invoker.preview(chunk.content()),
                            chunk.courseId()
                        ));
                    }
                } catch (Exception ex) {
                    log.warn("[AI][RAG] stream sources failed | course={} | msg={}", courseId, ex.getMessage());
                }
            }
            EvidenceChainService evidenceChainService = evidenceChainServiceProvider.getIfAvailable();
            if (evidenceChainService != null && (answerNowSignal == null || !answerNowSignal.getAsBoolean())) {
                List<EvidenceItem> collected = evidenceChainService.collectCourseEvidence(courseId, userId, message);
                if (collected != null && !collected.isEmpty()) {
                    evidence.addAll(collected);
                }
            }
        }
        if (onEvidence != null) {
            onEvidence.accept(evidence);
        }

        boolean hasExtraContext = extraContext != null && extraContext.hasContent();
        if (invoker.isMock()) {
            String reply = buildMockAssistantReply(courseId, message, history);
            if (hasExtraContext) {
                reply = "【伴读与引用上下文已挂载】\n" + reply;
            }
            boolean simulateTruncate = message != null && message.contains("[MOCK_TRUNCATE]");
            if (simulateTruncate) {
                reply = reply + "\n（模拟模型达到最大输出 token 上限，内容在此截断，可点击「继续生成」接续后续分析…）";
            }
            String finishReason = simulateTruncate ? "length" : "stop";
            StringBuilder emitted = new StringBuilder();
            int chunkSize = 24;
            for (int i = 0; i < reply.length(); i += chunkSize) {
                if (stopSignal != null && stopSignal.getAsBoolean()) {
                    break;
                }
                String piece = reply.substring(i, Math.min(reply.length(), i + chunkSize));
                emitted.append(piece);
                if (onDelta != null) {
                    onDelta.accept(piece);
                }
            }
            String finalAnswer = emitted.toString();
            return new AiController.AssistantChatResponse(
                finalAnswer, sources, evidence, List.of(), finishReason, "length".equalsIgnoreCase(finishReason));
        }

        List<Message> messages = new ArrayList<>();
        CourseAiProfile profile = fetchAiProfile(courseId);
        messages.add(new SystemMessage(buildAssistantSystemPrompt(profile)));
        for (Map<String, String> item : normalizeHistory(history)) {
            String role = item.getOrDefault("role", "user");
            String text = item.getOrDefault("text", "");
            if ("ai".equalsIgnoreCase(role) || "assistant".equalsIgnoreCase(role)) {
                messages.add(new AssistantMessage(text));
            } else {
                messages.add(new UserMessage(text));
            }
        }
        StringBuilder prompt = new StringBuilder();
        String courseSummary = buildCourseContext(courseId);
        if (!courseSummary.isBlank()) {
            prompt.append(courseSummary).append("\n\n");
        }
        appendProfileContext(prompt, profile);
        String memoryContext = loadMemoryContext(userId, courseId, sessionId, turnId);
        if (!memoryContext.isBlank()) {
            prompt.append(memoryContext).append("\n\n");
        }
        if (hasExtraContext && StringUtils.hasText(extraContext.promptBlock())) {
            prompt.append(extraContext.promptBlock()).append("\n\n");
        }
        if (!(answerNowSignal != null && answerNowSignal.getAsBoolean())) {
            String ragContext = loadRagContext(courseId, null, userId, message);
            if (!ragContext.isBlank()) {
                prompt.append("相关资料片段：").append(ragContext).append("\n\n");
            }
        }
        prompt.append("学生提问：").append(message);
        messages.add(new UserMessage(prompt.toString()));

        StringBuilder answerBuilder = new StringBuilder();
        final String[] finishReasonHolder = new String[] { "stop" };
        try {
            var flux = invoker.getChatModel().stream(new Prompt(messages));
            flux.takeWhile(resp -> stopSignal == null || !stopSignal.getAsBoolean())
                .doOnNext(resp -> {
                    if (resp == null || resp.getResult() == null) {
                        return;
                    }
                    var output = resp.getResult().getOutput();
                    String delta = output == null ? null : output.getText();
                    if (delta != null && !delta.isEmpty()) {
                        answerBuilder.append(delta);
                        if (onDelta != null) {
                            onDelta.accept(delta);
                        }
                    }
                    var meta = resp.getResult().getMetadata();
                    if (meta != null && StringUtils.hasText(meta.getFinishReason())) {
                        finishReasonHolder[0] = meta.getFinishReason().trim();
                    }
                })
                .blockLast(java.time.Duration.ofMillis(Math.max(invoker.getTimeoutMillis(), 60_000L)));
        } catch (Exception ex) {
            if (answerBuilder.isEmpty()) {
                String fallback = invoker.callWithTimeout(() ->
                    invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
                if (fallback != null && !fallback.isEmpty()) {
                    answerBuilder.append(fallback);
                    if (onDelta != null) {
                        onDelta.accept(fallback);
                    }
                }
            } else {
                log.warn("[AI][STREAM] stream ended early with partial text: {}", ex.getMessage());
            }
        }
        String finishReason = normalizeFinishReason(finishReasonHolder[0]);
        return new AiController.AssistantChatResponse(
            answerBuilder.toString(),
            sources,
            evidence,
            List.of(),
            finishReason,
            "length".equalsIgnoreCase(finishReason));
    }

    private String normalizeFinishReason(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "stop";
        }
        String lower = raw.trim().toLowerCase();
        if ("length".equals(lower) || "max_tokens".equals(lower)) {
            return "length";
        }
        return raw.trim();
    }

    public AiController.AssistantChatResponse groundedAssistantChatWithEvidence(
            Long userId,
            Long courseId,
            String message,
            List<EvidenceItem> strongEvidence,
            List<Map<String, String>> history) {
        List<EvidenceItem> selectedEvidence = strongEvidence == null ? List.of() : List.copyOf(strongEvidence);
        if (selectedEvidence.isEmpty()) {
            throw new BizException(422, "Grounded answer requires selected evidence");
        }
        List<Map<String, String>> normalizedHistory = normalizeHistory(history);
        if (invoker.isMock()) {
            String answer = "Mock grounded answer（课程 " + courseId + "）：已基于 "
                + selectedEvidence.size() + " 条授权证据回答。";
            return new AiController.AssistantChatResponse(answer, List.of(), selectedEvidence, List.of());
        }

        invoker.ensureCapability("AI 循证学习助手");
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("""
            你是一名严格循证学习助手。必须只基于本次提示中“授权强证据”部分回答。
            不得使用普通 RAG 上下文、课程背景、记忆、缓存、历史消息或外部知识作为事实依据。
            如果授权强证据不足以回答，直接说明“证据不足，无法基于当前资料回答”。
            回答中的事实性陈述必须能追溯到证据编号，例如 [E1]。
            """.strip()));
        for (Map<String, String> item : normalizedHistory) {
            String role = item.getOrDefault("role", "user");
            String text = item.getOrDefault("text", "");
            String markedText = "历史消息（仅用于理解追问，不可作为事实依据）：" + text;
            if ("ai".equalsIgnoreCase(role) || "assistant".equalsIgnoreCase(role)) {
                messages.add(new AssistantMessage(markedText));
            } else {
                messages.add(new UserMessage(markedText));
            }
        }
        messages.add(new UserMessage(buildGroundedUserPrompt(courseId, message, selectedEvidence)));

        log.info("[AI] grounded assistant request | userId={} | courseId={} | historyCount={} | evidenceCount={} | questionLength={}",
            userId, courseId, normalizedHistory.size(), selectedEvidence.size(), textLength(message));
        String answer = invoker.callWithTimeout("assistant-grounded", () ->
            invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
        log.info("[AI] grounded assistant response | userId={} | courseId={} | evidenceCount={} | answerLength={}",
            userId, courseId, selectedEvidence.size(), textLength(answer));
        return new AiController.AssistantChatResponse(answer, List.of(), selectedEvidence, List.of());
    }

    public List<AiController.AssistantMemoryView> createMemorySuggestions(Long userId,
                                                                          Long courseId,
                                                                          String message,
                                                                          Long sessionId,
                                                                          String turnId) {
        AssistantMemoryService memoryService = assistantMemoryServiceProvider.getIfAvailable();
        if (userId == null || memoryService == null) {
            return List.of();
        }
        try {
            return memoryService.suggestFromChatTurn(userId, courseId, message, sessionId, turnId);
        } catch (BizException ex) {
            log.warn("[AI][Memory] create chat suggestion failed | course={} | msg={}", courseId, ex.getMessage());
            return List.of();
        }
    }

    /**
     * 构建课程上下文摘要，供提示词使用。
     */
    String buildCourseContext(Long courseId) {
        CourseMapper courseMapper = courseMapperProvider.getIfAvailable();
        if (courseId == null || courseMapper == null) {
            return "";
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        lines.add("课程概览");
        if (course.getTitle() != null && !course.getTitle().isBlank()) {
            lines.add("课程名称：" + course.getTitle());
        }
        if (course.getDescription() != null && !course.getDescription().isBlank()) {
            lines.add("课程简介：" + course.getDescription());
        }
        if (course.getTags() != null && !course.getTags().isBlank()) {
            lines.add("课程标签：" + course.getTags());
        }
        SectionMapper sectionMapper = sectionMapperProvider.getIfAvailable();
        if (sectionMapper != null) {
            List<Section> sections = sectionMapper.selectList(new LambdaQueryWrapper<Section>()
                .eq(Section::getCourseId, courseId)
                .orderByAsc(Section::getSort));
            if (!sections.isEmpty()) {
                StringBuilder titles = new StringBuilder();
                sections.stream()
                    .filter(section -> section.getTitle() != null && !section.getTitle().isBlank())
                    .limit(5)
                    .forEach(section -> titles.append(section.getTitle()).append(" / "));
                if (titles.length() > 0) {
                    titles.setLength(titles.length() - 3);
                    lines.add("主要章节：" + titles);
                }
            }
        }
        return String.join("\n", lines).strip();
    }

    /**
     * 构建章节上下文摘要，供题目生成等场景使用。
     */
    String buildSectionContext(Long sectionId) {
        SectionMapper sectionMapper = sectionMapperProvider.getIfAvailable();
        if (sectionId == null || sectionMapper == null) {
            return "";
        }
        Section section = sectionMapper.selectById(sectionId);
        if (section == null) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        lines.add("章节信息");
        if (section.getTitle() != null && !section.getTitle().isBlank()) {
            lines.add("章节标题：" + section.getTitle());
        }
        if (section.getSort() != null) {
            lines.add("章节排序：第 " + section.getSort() + " 节");
        }
        String courseContext = buildCourseContext(section.getCourseId());
        if (!courseContext.isBlank()) {
            lines.add(courseContext);
        }
        return String.join("\n", lines).strip();
    }

    private String loadRagContext(Long courseId, Long classId, Long userId, String query) {
        RagService ragService = ragServiceProvider.getIfAvailable();
        if (!ragSearchEnabled || ragService == null) {
            return "";
        }
        try {
            var chunks = userId != null
                ? ragService.searchCourseVisibleEnhancedForStudent(query, courseId, userId, ragSearchTopK, 1.5, true)
                : ragService.searchEnhancedWithoutPrivate(query, courseId, classId, ragSearchTopK, 1.5, true);
            return chunks.stream()
                .map(chunk -> "【" + invoker.preview(resolveSourceLabel(chunk.source(), chunk.meta())) + "】" + invoker.preview(chunk.content()))
                .collect(Collectors.joining(" | "));
        } catch (Exception ex) {
            log.warn("[AI][RAG] load context failed | course={} | class={} | msg={}", courseId, classId, ex.getMessage());
            return "";
        }
    }

    private String loadMemoryContext(Long userId, Long courseId, Long sessionId, String turnId) {
        AssistantMemoryService memoryService = assistantMemoryServiceProvider.getIfAvailable();
        if (userId == null || memoryService == null) {
            return "";
        }
        try {
            String context = memoryService.buildPromptContext(userId, courseId, sessionId, turnId);
            return context == null ? "" : context;
        } catch (BizException ex) {
            throw ex;
        }
    }

    private String resolveSourceLabel(String source, Map<String, Object> meta) {
        if (meta != null) {
            Object fileName = meta.get("fileName");
            if (fileName != null) {
                String text = fileName.toString();
                if (StringUtils.hasText(text)) {
                    return text;
                }
            }
        }
        return source;
    }

    private String buildGroundedUserPrompt(Long courseId, String message, List<EvidenceItem> evidence) {
        return "课程ID：" + courseId + "\n"
            + "学生问题：" + sanitizeForPrompt(message) + "\n\n"
            + "授权强证据：\n"
            + formatEvidenceForPrompt(evidence)
            + "\n\n请只基于以上授权强证据回答。";
    }

    private String formatEvidenceForPrompt(List<EvidenceItem> evidence) {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < evidence.size(); i++) {
            EvidenceItem item = evidence.get(i);
            lines.add("[E" + (i + 1) + "]"
                + " type=" + sanitizeForPrompt(item.type())
                + " sourceId=" + item.sourceId()
                + " title=" + sanitizeForPrompt(item.title())
                + " source=" + sanitizeForPrompt(item.source())
                + " courseId=" + item.courseId()
                + " sectionId=" + item.sectionId()
                + " resourceId=" + item.resourceId()
                + " documentId=" + item.documentId()
                + "\n内容：" + sanitizeForPrompt(item.snippet()));
        }
        return String.join("\n", lines);
    }

    private String sanitizeForPrompt(Object value) {
        if (value == null) {
            return "";
        }
        return value.toString()
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replaceAll("\\p{Cntrl}", " ")
            .strip();
    }

    private int textLength(String text) {
        return text == null ? 0 : text.length();
    }

    private CourseAiProfile fetchAiProfile(Long courseId) {
        CourseAiProfileMapper courseAiProfileMapper = courseAiProfileMapperProvider.getIfAvailable();
        if (courseId == null || courseAiProfileMapper == null) {
            return null;
        }
        return courseAiProfileMapper.selectOne(new LambdaQueryWrapper<CourseAiProfile>()
            .eq(CourseAiProfile::getCourseId, courseId));
    }

    private String buildAssistantSystemPrompt(CourseAiProfile profile) {
        if (profile == null || !Boolean.TRUE.equals(profile.getEnabled())) {
            return "你是一名学习助手，仅围绕课程内的知识点回答，并提供简洁可执行的行动建议。";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("你是课程的专属 AI 助教");
        if (StringUtils.hasText(profile.getPersonaName())) {
            builder.append("【").append(profile.getPersonaName()).append("】");
        }
        builder.append("，请遵循以下设定回答：\n");
        if (StringUtils.hasText(profile.getPersonaDescription())) {
            builder.append("- 人设：").append(profile.getPersonaDescription()).append("\n");
        }
        if (StringUtils.hasText(profile.getTone())) {
            builder.append("- 语气：").append(profile.getTone()).append("\n");
        }
        if (profile.getExpertiseLevel() != null) {
            builder.append("- 专业度：").append(clampScore(profile.getExpertiseLevel())).append("/100\n");
        }
        if (profile.getFriendlinessLevel() != null) {
            builder.append("- 亲和度：").append(clampScore(profile.getFriendlinessLevel())).append("/100\n");
        }
        if (profile.getCitationPreference() != null) {
            builder.append("- 引用要求：").append(clampScore(profile.getCitationPreference())).append("/100\n");
        }
        builder.append("- 始终围绕课程内容回答，并提供可执行的复习或实践建议。");
        if (StringUtils.hasText(profile.getResponseGuidelines())) {
            builder.append("\n详细回答指南：\n").append(profile.getResponseGuidelines());
        }
        return builder.toString();
    }

    private void appendProfileContext(StringBuilder prompt, CourseAiProfile profile) {
        if (profile == null) {
            return;
        }
        if (StringUtils.hasText(profile.getKnowledgeOutline())) {
            prompt.append("课程知识大纲：\n")
                .append(profile.getKnowledgeOutline().strip())
                .append("\n\n");
        }
        if (Boolean.TRUE.equals(profile.getEnabled()) && StringUtils.hasText(profile.getSampleQuestions())) {
            prompt.append("示例提问：\n")
                .append(profile.getSampleQuestions().strip())
                .append("\n\n");
        }
    }

    private String buildMockAssistantReply(Long courseId, String message, List<Map<String, String>> history) {
        int historyCount = history == null ? 0 : history.size();
        StringBuilder builder = new StringBuilder();
        builder.append("Mock AI 学习助手回复");
        if (courseId != null) {
            builder.append("（课程 ").append(courseId).append("）");
        }
        builder.append("：");
        if (message != null && !message.isBlank()) {
            builder.append("已收到你的问题「").append(invoker.preview(message)).append("」。");
        } else {
            builder.append("已收到你的问题。");
        }
        builder.append(" 当前处于 Mock 模式，历史消息数 ").append(historyCount).append("。");
        return builder.toString();
    }

    private List<Map<String, String>> normalizeHistory(List<Map<String, String>> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        LinkedList<Map<String, String>> queue = new LinkedList<>(history);
        while (queue.size() > historyMax) {
            queue.removeFirst();
        }
        return new ArrayList<>(queue);
    }

    private int clampScore(Integer value) {
        int val = value == null ? 0 : value;
        if (val < 0) {
            return 0;
        }
        if (val > 100) {
            return 100;
        }
        return val;
    }
}
