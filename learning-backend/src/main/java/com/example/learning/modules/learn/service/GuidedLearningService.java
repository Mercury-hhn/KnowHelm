package com.example.learning.modules.learn.service;

import com.example.learning.ai.JsonUtils;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.SectionMapper;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PreDestroy;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;

/**
 * 引导式学习服务
 * 实现知识点定位、交互式讲解生成、学习总结等功能
 */
@Slf4j
@Service
public class GuidedLearningService {

    private final ChatModel chatModel;
    private final SectionMapper sectionMapper;
    private final AdminSettingsService adminSettingsService;
    private final boolean mock;
    private final boolean modelMissing;
    private final long timeoutMillis;
    private final ExecutorService executorService;

    public GuidedLearningService(
            ObjectProvider<ChatModel> chatModelProvider,
            ObjectProvider<SectionMapper> sectionMapperProvider,
            AdminSettingsService adminSettingsService,
            @Value("${ai.mock-enabled:true}") boolean mock,
            @Value("${ai.timeout-millis:30000}") long timeoutMillis) {
        this.chatModel = chatModelProvider.getIfAvailable();
        this.mock = mock;
        this.modelMissing = this.chatModel == null;
        this.timeoutMillis = timeoutMillis;
        this.sectionMapper = sectionMapperProvider.getIfAvailable();
        this.adminSettingsService = Objects.requireNonNull(adminSettingsService);
        this.executorService = Executors.newFixedThreadPool(2);
        if (!this.mock && this.modelMissing) {
            log.warn("[GuidedLearning] ChatModel missing while mock mode disabled; guided learning will return unavailable errors.");
        }
    }

    @PreDestroy
    public void shutdown() {
        executorService.shutdownNow();
    }

    /**
     * 定位章节核心知识点
     * @param sectionId 章节ID
     * @param maxPoints 最大知识点数量
     */
    public KnowledgePointsResult locateKnowledgePoints(Long sectionId, int maxPoints) {
        adminSettingsService.requireAiEnabled();
        long startTime = System.currentTimeMillis();
        
        if (mock) {
            return generateMockKnowledgePoints(sectionId, maxPoints, startTime);
        }
        ensureCapability("智能导学知识点分析");

        Section section = sectionMapper != null ? sectionMapper.selectById(sectionId) : null;
        String sectionTitle = section != null ? section.getTitle() : "未知章节";
        
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("""
            你是一名教学设计专家，请分析章节内容并提取核心知识点。
            
            输出要求：严格JSON格式
            {
              "knowledgePoints": [
                {
                  "id": "kp_1",
                  "name": "知识点名称",
                  "type": "concept/theorem/formula/example",
                  "importance": 1-5,
                  "description": "简要描述",
                  "prerequisites": ["前置知识点ID"],
                  "estimatedMinutes": 10
                }
              ],
              "learningPath": ["kp_1", "kp_2", "kp_3"],
              "totalEstimatedMinutes": 30
            }
            """));
        
        messages.add(new UserMessage("请分析章节【" + sectionTitle + "】，提取最多" + maxPoints + "个核心知识点，并给出推荐学习顺序。"));
        
        log.info("[GuidedLearning] locate | sectionId={} | maxPoints={}", sectionId, maxPoints);
        
        try {
            String raw = callWithTimeout(() -> chatModel.call(new Prompt(messages)).getResult().getOutput().getText());
            Map<String, Object> result = JsonUtils.parseJson(raw);
            
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> points = (List<Map<String, Object>>) result.get("knowledgePoints");
            @SuppressWarnings("unchecked")
            List<String> path = (List<String>) result.get("learningPath");
            Object totalMin = result.get("totalEstimatedMinutes");
            
            return new KnowledgePointsResult(
                points != null ? points : List.of(),
                path != null ? path : List.of(),
                totalMin != null ? ((Number) totalMin).intValue() : 0,
                System.currentTimeMillis() - startTime,
                false
            );
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[GuidedLearning] locate failed", e);
            throw new BizException(503, "智能导学知识点分析暂不可用，请稍后再试");
        }
    }

    /**
     * 生成知识点的交互式讲解内容
     * @param knowledgePointName 知识点名称
     * @param sectionId 所属章节ID
     */
    public InteractiveExplanation generateExplanation(String knowledgePointName, Long sectionId) {
        adminSettingsService.requireAiEnabled();
        long startTime = System.currentTimeMillis();
        
        if (mock) {
            return generateMockExplanation(knowledgePointName, startTime);
        }
        ensureCapability("智能导学讲解生成");

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("""
            你是一名优秀的讲师，请为学生生成知识点的交互式讲解内容。
            
            输出要求：严格JSON格式
            {
              "title": "知识点标题",
              "introduction": "引入说明（1-2句话）",
              "coreContent": "核心内容（详细讲解）",
              "keyPoints": ["要点1", "要点2", "要点3"],
              "examples": [
                {"title": "例题标题", "content": "例题内容", "solution": "解题步骤"}
              ],
              "visualizationType": "flowchart/diagram/animation/none",
              "visualizationData": {},
              "practiceQuestions": [
                {"question": "练习题", "answer": "答案", "hint": "提示"}
              ],
              "summary": "总结（1-2句话）"
            }
            """));
        
        messages.add(new UserMessage("请为知识点【" + knowledgePointName + "】生成详细的交互式讲解内容，包括核心概念、示例和练习题。"));
        
        log.info("[GuidedLearning] explain | knowledgePoint={}", knowledgePointName);
        
        try {
            String raw = callWithTimeout(() -> chatModel.call(new Prompt(messages)).getResult().getOutput().getText());
            Map<String, Object> result = JsonUtils.parseJson(raw);
            
            return new InteractiveExplanation(
                (String) result.getOrDefault("title", knowledgePointName),
                (String) result.getOrDefault("introduction", ""),
                (String) result.getOrDefault("coreContent", ""),
                castToStringList(result.get("keyPoints")),
                castToMapList(result.get("examples")),
                (String) result.getOrDefault("visualizationType", "none"),
                result.get("visualizationData"),
                castToMapList(result.get("practiceQuestions")),
                (String) result.getOrDefault("summary", ""),
                System.currentTimeMillis() - startTime,
                false
            );
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[GuidedLearning] explain failed", e);
            throw new BizException(503, "智能导学讲解暂不可用，请稍后再试");
        }
    }

    /**
     * 生成学习总结报告
     * @param sectionId 章节ID
     * @param learnedPoints 已学习的知识点
     * @param studyMinutes 学习时长（分钟）
     */
    public LearningSummary generateSummary(Long sectionId, List<String> learnedPoints, int studyMinutes) {
        adminSettingsService.requireAiEnabled();
        long startTime = System.currentTimeMillis();
        
        if (mock) {
            return generateMockSummary(learnedPoints, studyMinutes, startTime);
        }
        ensureCapability("智能导学学习总结");

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("""
            你是一名学习顾问，请根据学生的学习记录生成个性化的学习总结。
            
            输出要求：严格JSON格式
            {
              "overallProgress": 80,
              "masteredPoints": ["已掌握的知识点"],
              "needsReview": ["需要复习的知识点"],
              "strengths": "学习表现优势",
              "improvements": "可改进之处",
              "nextSteps": ["下一步学习建议"],
              "encouragement": "鼓励语",
              "estimatedMastery": 75
            }
            """));
        
        String pointsStr = learnedPoints != null ? String.join(", ", learnedPoints) : "无";
        messages.add(new UserMessage(
            "学生已学习以下知识点：" + pointsStr + 
            "，共学习" + studyMinutes + "分钟。请生成学习总结报告。"
        ));
        
        log.info("[GuidedLearning] summary | points={} | minutes={}", learnedPoints, studyMinutes);
        
        try {
            String raw = callWithTimeout(() -> chatModel.call(new Prompt(messages)).getResult().getOutput().getText());
            Map<String, Object> result = JsonUtils.parseJson(raw);
            
            return new LearningSummary(
                getIntValue(result, "overallProgress", 0),
                castToStringList(result.get("masteredPoints")),
                castToStringList(result.get("needsReview")),
                (String) result.getOrDefault("strengths", ""),
                (String) result.getOrDefault("improvements", ""),
                castToStringList(result.get("nextSteps")),
                (String) result.getOrDefault("encouragement", ""),
                getIntValue(result, "estimatedMastery", 0),
                System.currentTimeMillis() - startTime,
                false
            );
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[GuidedLearning] summary failed", e);
            throw new BizException(503, "智能导学学习总结暂不可用，请稍后再试");
        }
    }

    // ========== Mock Data Generators ==========

    private KnowledgePointsResult generateMockKnowledgePoints(Long sectionId, int maxPoints, long startTime) {
        List<Map<String, Object>> points = new ArrayList<>();
        for (int i = 1; i <= Math.min(maxPoints, 5); i++) {
            Map<String, Object> point = new HashMap<>();
            point.put("id", "kp_" + i);
            point.put("name", "知识点" + i);
            point.put("type", i % 2 == 0 ? "concept" : "theorem");
            point.put("importance", 5 - i + 1);
            point.put("description", "这是Mock生成的知识点" + i + "的描述");
            point.put("prerequisites", i > 1 ? List.of("kp_" + (i - 1)) : List.of());
            point.put("estimatedMinutes", 10);
            points.add(point);
        }
        
        List<String> path = points.stream().map(p -> (String) p.get("id")).toList();
        return new KnowledgePointsResult(points, path, maxPoints * 10, System.currentTimeMillis() - startTime, true);
    }

    private InteractiveExplanation generateMockExplanation(String name, long startTime) {
        return new InteractiveExplanation(
            name,
            "这是【" + name + "】的引入说明。",
            "这是Mock生成的核心内容讲解，实际环境会调用DeepSeek API生成详细内容。",
            List.of("要点1：基础概念", "要点2：应用场景", "要点3：注意事项"),
            List.of(Map.of("title", "示例1", "content", "示例内容", "solution", "解题步骤")),
            "diagram",
            Map.of("type", "mock"),
            List.of(Map.of("question", "练习题", "answer", "答案", "hint", "提示")),
            "总结：这是Mock模式生成的示例总结。",
            System.currentTimeMillis() - startTime,
            true
        );
    }

    private LearningSummary generateMockSummary(List<String> points, int minutes, long startTime) {
        return new LearningSummary(
            80,
            points != null ? points : List.of("知识点1", "知识点2"),
            List.of("需要复习的知识点"),
            "学习态度积极，理解能力强",
            "建议多做练习题巩固知识",
            List.of("继续学习下一章节", "复习本章重点内容"),
            "很棒！继续保持这样的学习状态！",
            75,
            System.currentTimeMillis() - startTime,
            true
        );
    }

    // ========== Helper Methods ==========

    private <T> T callWithTimeout(Callable<T> callable) {
        try {
            Future<T> future = executorService.submit(() -> {
                adminSettingsService.requireAiEnabled();
                return callable.call();
            });
            return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (BizException e) {
            throw e;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof BizException bizException) {
                throw bizException;
            }
            throw new RuntimeException("AI调用失败: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new RuntimeException("AI调用失败: " + e.getMessage(), e);
        }
    }

    private void ensureCapability(String capabilityName) {
        if (mock) {
            return;
        }
        if (modelMissing) {
            throw new BizException(503, capabilityName + " 当前未接入真实模型服务");
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> castToStringList(Object obj) {
        if (obj instanceof List<?> list) {
            return list.stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .toList();
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> castToMapList(Object obj) {
        if (obj instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> converted = new HashMap<>();
                    map.forEach((k, v) -> converted.put(k.toString(), v));
                    result.add(converted);
                }
            }
            return result;
        }
        return List.of();
    }

    private int getIntValue(Map<String, Object> map, String key, int defaultValue) {
        Object value = map.get(key);
        if (value instanceof Number num) {
            return num.intValue();
        }
        return defaultValue;
    }

    // ========== Result Records ==========

    public record KnowledgePointsResult(
        List<Map<String, Object>> knowledgePoints,
        List<String> learningPath,
        int totalEstimatedMinutes,
        long durationMs,
        boolean mock
    ) {}

    public record InteractiveExplanation(
        String title,
        String introduction,
        String coreContent,
        List<String> keyPoints,
        List<Map<String, Object>> examples,
        String visualizationType,
        Object visualizationData,
        List<Map<String, Object>> practiceQuestions,
        String summary,
        long durationMs,
        boolean mock
    ) {}

    public record LearningSummary(
        int overallProgress,
        List<String> masteredPoints,
        List<String> needsReview,
        String strengths,
        String improvements,
        List<String> nextSteps,
        String encouragement,
        int estimatedMastery,
        long durationMs,
        boolean mock
    ) {}
}
