package com.example.learning.modules.rag;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本预处理与切分：粗粒度清洗 + 按字数切片（200-500 字）便于向量化。
 */
public final class TextSplitter {

    private TextSplitter() {
    }

    public static List<String> split(String raw, int minLen, int maxLen) {
        if (raw == null || raw.trim().isEmpty()) {
            return List.of();
        }
        String cleaned = normalize(raw);
        List<String> chunks = new ArrayList<>();
        int length = cleaned.length();
        int cursor = 0;
        while (cursor < length) {
            int end = Math.min(cursor + maxLen, length);
            // 尽量在句号或换行处分段
            int bestBreak = findBreak(cleaned, cursor, end, minLen);
            chunks.add(cleaned.substring(cursor, bestBreak).trim());
            cursor = bestBreak;
        }
        return chunks;
    }

    private static String normalize(String text) {
        return text
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replaceAll("[\\t\\f]+", " ")
            .replaceAll("\\s{2,}", " ")
            .trim();
    }

    private static int findBreak(String text, int start, int end, int minLen) {
        int len = text.length();
        int targetMin = Math.min(len, start + minLen);
        int best = end;
        for (int i = end - 1; i >= targetMin; i--) {
            char c = text.charAt(i);
            if (c == '。' || c == '.' || c == '!' || c == '?' || c == '\n') {
                best = i + 1;
                break;
            }
        }
        return best;
    }
}
