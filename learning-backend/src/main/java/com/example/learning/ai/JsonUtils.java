package com.example.learning.ai;
import lombok.Data;

import com.example.learning.common.exception.BizException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * JSON 工具：用于解析 AI 返回的 JSON 字符串。
 */
@Data
public class JsonUtils {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static Map<String, Object> parseJson(String json) {
        try {
            return MAPPER.readValue(extractJsonObject(json), Map.class);
        } catch (JsonProcessingException e) {
            throw new BizException(500, "AI 返回格式错误：" + e.getMessage());
        }
    }

    public static List<Map<String, Object>> parseList(String json) {
        try {
            return MAPPER.readValue(extractJsonArray(json), List.class);
        } catch (JsonProcessingException e) {
            throw new BizException(500, "AI 返回格式错误：" + e.getMessage());
        }
    }

    private static String extractJsonObject(String raw) {
        String normalized = stripMarkdownFence(raw);
        int start = normalized.indexOf('{');
        int end = normalized.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return normalized.substring(start, end + 1);
        }
        return normalized;
    }

    private static String extractJsonArray(String raw) {
        String normalized = stripMarkdownFence(raw);
        int start = normalized.indexOf('[');
        int end = normalized.lastIndexOf(']');
        if (start >= 0 && end > start) {
            return normalized.substring(start, end + 1);
        }
        return normalized;
    }

    private static String stripMarkdownFence(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstNewline = trimmed.indexOf('\n');
        if (firstNewline < 0) {
            return trimmed;
        }
        String body = trimmed.substring(firstNewline + 1);
        int fenceIndex = body.lastIndexOf("```");
        if (fenceIndex >= 0) {
            body = body.substring(0, fenceIndex);
        }
        return body.trim();
    }
}
