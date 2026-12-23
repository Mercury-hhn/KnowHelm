package com.example.learning.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * AI 评分子服务：负责作业自动评分，根据评分标准与提交内容调用模型返回分数和评语。
 */
@Slf4j
@Service
public class AiGradingSubService {

    private final AiModelInvoker invoker;

    public AiGradingSubService(AiModelInvoker invoker) {
        this.invoker = invoker;
    }

    /**
     * 作业自动评分：根据评分标准与提交内容调用模型返回分数、评语，Mock 模式下返回固定结果以便联调。
     */
    public AiService.GradeResult grade(String content, String rubric, int maxScore) {
        int safeMaxScore = Math.max(1, maxScore);
        String normalizedContent = normalizeInput(content, 2400);
        String normalizedRubric = normalizeInput(rubric, 1200);
        if (!StringUtils.hasText(normalizedContent)) {
            return new AiService.GradeResult(0, "未提交有效内容，建议补充答案后再评分。");
        }
        // P1-08: 优先校验全局 AI 开关，防止 Mock 模式绕过管理员禁用开关
        invoker.ensureCapability("AI 自动评分");
        if (invoker.isMock()) {
            int score = Math.max(1, safeMaxScore - Math.max(1, safeMaxScore / 5));
            return new AiService.GradeResult(score, "Mock 模式评分结果");
        }
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(
            "你是一名严格且稳定的助教，请严格依据评分标准逐项评分，只输出 JSON：{\"score\":int,\"comment\":string}。" +
                " score 必须是 0-" + safeMaxScore + " 之间的整数。" +
                " 评分时必须优先判断：1. 是否回答题目核心问题；2. 是否覆盖评分标准中的关键点；3. 是否存在事实性错误或逻辑错误；4. 表达是否清晰完整。" +
                " 如果答案答非所问、明显编造、与题目无关，score 必须显著降低。" +
                " 如果答案只罗列关键词、缺少解释，不得给高分。" +
                " comment 必须包含总评、一个主要优点、一个关键问题和一个明确改进建议，使用中文且不超过120字。"));
        messages.add(new UserMessage("评分标准：\n" + (StringUtils.hasText(normalizedRubric) ? normalizedRubric : "无明确 rubric，请按问题完整性、准确性与表达质量评分。") +
            "\n\n学生答案：\n" + normalizedContent));
        if (log.isInfoEnabled()) {
            log.info("[AI] grade request | rubricLength={} | contentLength={} | maxScore={}",
                textLength(normalizedRubric), textLength(normalizedContent), safeMaxScore);
        }
        String raw = invoker.callWithTimeout("ai-grade", () ->
            invoker.getChatModel().call(new Prompt(messages)).getResult().getOutput().getText());
        if (log.isInfoEnabled()) {
            log.info("[AI] grade response | rawLength={}", textLength(raw));
        }
        Map<String, Object> map = JsonUtils.parseJson(raw);
        int score = clampScore(readScore(map.get("score")), safeMaxScore);
        String comment = normalizeComment(readComment(map));
        return new AiService.GradeResult(score, comment);
    }

    private int readScore(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private int clampScore(int score, int maxScore) {
        return Math.max(0, Math.min(score, maxScore));
    }

    private String normalizeComment(Object value) {
        if (value == null) {
            return "AI 暂无建议";
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            return "AI 暂无建议";
        }
        return text.length() <= 120 ? text : text.substring(0, 120);
    }

    private String readComment(Map<String, Object> map) {
        for (String key : List.of("comment", "feedback", "reason", "summary")) {
            Object value = map.get(key);
            if (value != null && StringUtils.hasText(value.toString())) {
                return value.toString();
            }
        }
        return null;
    }

    private String normalizeInput(String text, int maxLength) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String normalized = text.trim().replaceAll("\\s+", " ");
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }

    private int textLength(String text) {
        return text == null ? 0 : text.length();
    }
}
